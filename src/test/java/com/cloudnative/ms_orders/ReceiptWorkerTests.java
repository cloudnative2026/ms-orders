package com.cloudnative.ms_orders;
import com.cloudnative.ms_orders.model.Receipt;
import com.cloudnative.ms_orders.repository.ReceiptRepository;
import com.cloudnative.ms_orders.service.*;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.transaction.CannotCreateTransactionException;
import java.util.List;
import static org.mockito.Mockito.*;

class ReceiptWorkerTests {
    final ReceiptRepository repo = mock(ReceiptRepository.class);
    final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    final ReceiptService service = mock(ReceiptService.class);
    final Channel channel = mock(Channel.class);
    final ReceiptWorker worker = new ReceiptWorker(repo, rabbit, service, "receipts.exchange", "receipts.generate");

    @Test void pendingJobsSurviveBrokerFailureAndAreRetried() throws Exception {
        var pending = new Receipt(); pending.setOrderId(42L);
        when(repo.findTop100ByGeneratedAtIsNullAndFailedAtIsNullOrderByRequestedAtAsc()).thenReturn(List.of(pending));
        doThrow(new AmqpException("offline")).doNothing().when(rabbit)
            .convertAndSend("receipts.exchange", "receipts.generate", (Object)42L);
        worker.dispatch();
        worker.dispatch();
        verify(rabbit, times(2)).convertAndSend("receipts.exchange", "receipts.generate", (Object)42L);
        verify(repo, never()).delete(any());
        worker.receive(42L, channel, 7L);
        verify(service).generate(42L);
        verify(channel).basicAck(7L, false);
    }

    @Test void recoverableErrorsAreRequeuedWithoutMarkingFailed() throws Exception {
        doThrow(new CannotCreateTransactionException("db down")).doThrow(new CannotAcquireLockException("lock"))
            .when(service).generate(42L);
        worker.receive(42L, channel, 7L);
        worker.receive(42L, channel, 8L);
        verify(channel).basicNack(7L, false, true);
        verify(channel).basicNack(8L, false, true);
        verify(service, never()).markFailed(anyLong());
    }

    @Test void nonRecoverableErrorsGoToDlqAndMarkReceiptFailed() throws Exception {
        doThrow(new IllegalStateException("bad snapshot")).when(service).generate(42L);
        worker.receive(42L, channel, 7L);
        verify(channel).basicNack(7L, false, false);
        verify(service).markFailed(42L);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
    }
}
