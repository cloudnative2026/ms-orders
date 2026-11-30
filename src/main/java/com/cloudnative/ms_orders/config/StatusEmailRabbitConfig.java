package com.cloudnative.ms_orders.config;
import org.springframework.amqp.core.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
@Configuration
public class StatusEmailRabbitConfig {
    @Bean public Declarables statusEmailTopology(@Value("${app.email.exchange}") String exchange,
            @Value("${app.email.queue}") String queue,@Value("${app.email.routing-key}") String key,
            @Value("${app.rabbitmq.dead-letter-routing-key}") String failed) {
        var ex=new DirectExchange(exchange);
        var q=QueueBuilder.durable(queue).deadLetterExchange(exchange+".dlx").deadLetterRoutingKey(failed).build();
        var dlx=new DirectExchange(exchange+".dlx");
        var dlq=QueueBuilder.durable(queue+".dlq").build();
        return new Declarables(ex,q,BindingBuilder.bind(q).to(ex).with(key),dlx,dlq,BindingBuilder.bind(dlq).to(dlx).with(failed));
    }
}
