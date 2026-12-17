package com.hmdp.mq;

import com.hmdp.entity.VoucherOrder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.concurrent.TimeUnit;

/**
 * 秒杀订单消息生产者：同步等待 RabbitMQ 的 publisher confirm，
 * 发送失败（连接异常、交换机 nack、超时、无法路由）时抛出异常，由调用方补偿 Redis。
 */
@Slf4j
@Component
public class SeckillOrderProducer {

    @Resource
    private RabbitTemplate rabbitTemplate;

    /** 等待 broker 确认的超时时间（毫秒） */
    @Value("${lexiang.seckill.confirm-timeout:3000}")
    private long confirmTimeout;

    public void sendOrder(VoucherOrder order) {
        CorrelationData correlationData = new CorrelationData(order.getId().toString());
        rabbitTemplate.convertAndSend(MqConstants.SECKILL_ORDER_EXCHANGE, MqConstants.SECKILL_ORDER_KEY,
                order, correlationData);
        CorrelationData.Confirm confirm;
        try {
            confirm = correlationData.getFuture().get(confirmTimeout, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待 RabbitMQ 确认被中断，orderId=" + order.getId(), e);
        } catch (Exception e) {
            throw new IllegalStateException("等待 RabbitMQ 确认超时或失败，orderId=" + order.getId(), e);
        }
        if (confirm == null || !confirm.isAck()) {
            throw new IllegalStateException("RabbitMQ 交换机未确认订单消息，orderId=" + order.getId()
                    + (confirm == null ? "" : "，cause=" + confirm.getReason()));
        }
        if (correlationData.getReturnedMessage() != null) {
            throw new IllegalStateException("订单消息无法路由到队列，orderId=" + order.getId());
        }
    }
}
