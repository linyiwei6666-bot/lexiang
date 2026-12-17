package com.hmdp.config;

import com.hmdp.mq.MqConstants;
import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;


/**
 * RabbitMQ 配置：秒杀订单交换机 / 队列 / 死信队列，以及 JSON 消息转换器
 * 生产者确认、退回回调见 RabbitTemplateCallbackConfig
 */
@Configuration
public class RabbitMQConfig {

    /** 消息使用 JSON 序列化 */
    @Bean
    public MessageConverter messageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    // ---------------- 正常的秒杀订单交换机与队列 ----------------
    @Bean
    public DirectExchange seckillOrderExchange() {
        return ExchangeBuilder.directExchange(MqConstants.SECKILL_ORDER_EXCHANGE).durable(true).build();
    }

    @Bean
    public Queue seckillOrderQueue() {
        // 消费失败且不再重试（reject 且不重回队列）时，消息进入死信交换机
        return QueueBuilder.durable(MqConstants.SECKILL_ORDER_QUEUE)
                .deadLetterExchange(MqConstants.SECKILL_ORDER_DLX)
                .deadLetterRoutingKey(MqConstants.SECKILL_ORDER_DLQ_KEY)
                .build();
    }

    @Bean
    public Binding seckillOrderBinding() {
        return BindingBuilder.bind(seckillOrderQueue()).to(seckillOrderExchange()).with(MqConstants.SECKILL_ORDER_KEY);
    }

    // ---------------- 死信交换机与死信队列 ----------------
    @Bean
    public DirectExchange seckillOrderDlx() {
        return ExchangeBuilder.directExchange(MqConstants.SECKILL_ORDER_DLX).durable(true).build();
    }

    @Bean
    public Queue seckillOrderDlq() {
        return QueueBuilder.durable(MqConstants.SECKILL_ORDER_DLQ).build();
    }

    @Bean
    public Binding seckillOrderDlqBinding() {
        return BindingBuilder.bind(seckillOrderDlq()).to(seckillOrderDlx()).with(MqConstants.SECKILL_ORDER_DLQ_KEY);
    }

}
