package com.hmdp.mq;

/**
 * RabbitMQ 秒杀订单相关常量
 */
public class MqConstants {
    /** 秒杀订单交换机（direct） */
    public static final String SECKILL_ORDER_EXCHANGE = "seckill.order.exchange";
    /** 秒杀订单队列 */
    public static final String SECKILL_ORDER_QUEUE = "seckill.order.queue";
    /** 秒杀订单路由键 */
    public static final String SECKILL_ORDER_KEY = "seckill.order";

    /** 死信交换机 */
    public static final String SECKILL_ORDER_DLX = "seckill.order.dlx";
    /** 死信队列 */
    public static final String SECKILL_ORDER_DLQ = "seckill.order.dlq";
    /** 死信路由键 */
    public static final String SECKILL_ORDER_DLQ_KEY = "seckill.order.dlq";

    private MqConstants() {
    }
}
