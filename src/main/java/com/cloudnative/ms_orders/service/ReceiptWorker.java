package com.cloudnative.ms_orders.service;

import com.cloudnative.ms_orders.repository.ReceiptRepository;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import org.slf4j.*;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.receipts.worker-enabled", havingValue = "true", matchIfMissing = true)
public class ReceiptWorker {
    private static final Logger log = LoggerFactory.getLogger(ReceiptWorker.class);
    private final ReceiptRepository receipts;
    private final RabbitTemplate rabbit;
    private final ReceiptService service;
    private final String exchange;
    private final String key;
    public ReceiptWorker(ReceiptRepository receipts, RabbitTemplate rabbit, ReceiptService service,
            @Value("${app.receipts.exchange}") String exchange, @Value("${app.receipts.routing-key}") String key) {
        this.receipts = receipts; this.rabbit = rabbit; this.service = service;
        this.exchange = exchange; this.key = key;
    }
    // The database row is a durable outbox. Pending jobs are retried after outages;
    // duplicate deliveries are harmless because generation locks the row and checks READY.
    // Failed receipts are left out so a broken order does not refill the DLQ every cycle.
    @Scheduled(fixedDelayString = "${app.receipts.dispatch-delay:5000}")
    public void dispatch() {
        for (var receipt : receipts.findTop100ByGeneratedAtIsNullAndFailedAtIsNullOrderByRequestedAtAsc()) {
            try {
                rabbit.convertAndSend(exchange, key, receipt.getOrderId());
            } catch (AmqpException error) {
                log.warn("RabbitMQ no disponible; las boletas pendientes se reintentaran", error);
                break;
            }
        }
    }
    @RabbitListener(queues = "${app.receipts.queue}")
    public void receive(Long orderId, Channel channel, @Header(AmqpHeaders.DELIVERY_TAG) long tag) throws IOException {
        try {
            service.generate(orderId);
            channel.basicAck(tag, false);
            log.info("Boleta del pedido {} procesada", orderId);
        } catch (RuntimeException error) {
            if (ListenerErrors.isRecoverable(error)) {
                log.warn("Error transitorio con la boleta del pedido {}; se reintentara", orderId, error);
                channel.basicNack(tag, false, true);
                return;
            }
            log.error("La boleta del pedido {} no se puede generar; se envia a la DLQ", orderId, error);
            channel.basicNack(tag, false, false);
            try {
                service.markFailed(orderId);
            } catch (RuntimeException markError) {
                log.warn("No se pudo marcar como fallida la boleta del pedido {}", orderId, markError);
            }
        }
    }
}
