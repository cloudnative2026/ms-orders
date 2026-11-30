package com.cloudnative.ms_orders.service;

import com.cloudnative.ms_orders.repository.ReceiptRepository;
import org.slf4j.*;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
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
    @Scheduled(fixedDelayString = "${app.receipts.dispatch-delay:5000}")
    public void dispatch() {
        for (var receipt : receipts.findTop100ByGeneratedAtIsNullOrderByRequestedAtAsc()) {
            try {
                rabbit.convertAndSend(exchange, key, receipt.getOrderId());
            } catch (AmqpException error) {
                log.warn("RabbitMQ no disponible; las boletas pendientes se reintentaran", error);
                break;
            }
        }
    }
    @RabbitListener(queues = "${app.receipts.queue}")
    public void receive(Long orderId) {
        service.generate(orderId);
        log.info("Boleta del pedido {} procesada", orderId);
    }
}
