package com.cloudnative.ms_orders.config;

import org.springframework.amqp.core.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class ReceiptRabbitConfig {
    @Bean public Declarables receiptTopology(@Value("${app.receipts.exchange}") String exchangeName,
            @Value("${app.receipts.queue}") String queueName, @Value("${app.receipts.routing-key}") String key,
            @Value("${app.rabbitmq.dead-letter-routing-key}") String failed) {
        var exchange = new DirectExchange(exchangeName);
        var queue = QueueBuilder.durable(queueName).deadLetterExchange(exchangeName + ".dlx")
            .deadLetterRoutingKey(failed).build();
        var dlx = new DirectExchange(exchangeName + ".dlx");
        var dlq = QueueBuilder.durable(queueName + ".dlq").build();
        return new Declarables(exchange, queue, BindingBuilder.bind(queue).to(exchange).with(key),
            dlx, dlq, BindingBuilder.bind(dlq).to(dlx).with(failed));
    }
}
