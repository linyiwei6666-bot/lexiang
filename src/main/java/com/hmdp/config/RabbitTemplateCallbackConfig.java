package com.hmdp.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;

/**
 * 给自动配置创建的 RabbitTemplate 设置生产者确认 / 退回回调。
 * 单独放在一个组件里：如果放进 RabbitMQConfig，它注入 RabbitTemplate，
 * 而 RabbitTemplate 又依赖 RabbitMQConfig 里的 MessageConverter，会形成循环依赖。
 */
@Slf4j
@Component
public class RabbitTemplateCallbackConfig {

    @Resource
    private RabbitTemplate rabbitTemplate;

    /**
     * 生产者异步回调：
     * 1. ConfirmCallback：消息是否到达交换机（ack=false 表示交换机未收到）
     * 2. ReturnsCallback：消息到达交换机但没有路由到任何队列
     * 注意：这里只能记录日志/告警，无法在请求线程里同步回滚 Redis，
     * 同步发送失败的补偿在 VoucherOrderServiceImpl 中处理。
     */
    @PostConstruct
    public void initCallbacks() {
        rabbitTemplate.setConfirmCallback((correlationData, ack, cause) -> {
            if (!ack) {
                log.error("订单消息未被交换机接收，correlationData={}, cause={}", correlationData, cause);
            }
        });
        rabbitTemplate.setReturnsCallback(returned -> log.error(
                "订单消息无法路由到队列，exchange={}, routingKey={}, replyCode={}, replyText={}, message={}",
                returned.getExchange(), returned.getRoutingKey(), returned.getReplyCode(),
                returned.getReplyText(), returned.getMessage()));
    }
}
