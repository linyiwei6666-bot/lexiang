package com.hmdp.mq;

import com.hmdp.entity.VoucherOrder;
import com.hmdp.service.IVoucherOrderService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.nio.charset.StandardCharsets;

/**
 * 秒杀订单消费者：从 RabbitMQ 取出订单并持久化到 MySQL
 */
@Slf4j
@Component
public class SeckillOrderConsumer {

    @Resource
    private IVoucherOrderService voucherOrderService;

    /**
     * 正常队列消费者。
     * 抛出异常时由 Spring AMQP 按配置重试（默认最多 3 次），重试耗尽后 reject 且不重回队列，
     * 消息经死信交换机进入死信队列 seckill.order.dlq。
     */
    @RabbitListener(queues = MqConstants.SECKILL_ORDER_QUEUE)
    public void onOrderMessage(VoucherOrder voucherOrder) {
        voucherOrderService.handleVoucherOrder(voucherOrder);
    }

    /** 死信队列消费者：只记录告警日志，便于人工排查和补偿 */
    @RabbitListener(queues = MqConstants.SECKILL_ORDER_DLQ)
    public void onDeadLetter(Message message) {
        log.error("【告警】秒杀订单消息进入死信队列，请人工处理：{}",
                new String(message.getBody(), StandardCharsets.UTF_8));
    }
}
