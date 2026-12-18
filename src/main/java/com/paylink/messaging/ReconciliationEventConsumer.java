package com.paylink.messaging;

import com.paylink.reconciliation.ReconciliationService;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "paylink.messaging.rabbitmq-enabled", havingValue = "true", matchIfMissing = true)
public class ReconciliationEventConsumer {

    private final ReconciliationService reconciliationService;

    public ReconciliationEventConsumer(final ReconciliationService reconciliationService) {
        this.reconciliationService = reconciliationService;
    }

    @RabbitListener(queues = RabbitMqTopologyConfig.RECONCILIATION_QUEUE)
    public void handleReconciliationRequest(final ReconciliationRequestPayload payload) {
        reconciliationService.reconcile(
                payload.billerCode(),
                payload.fileDate(),
                payload.fileName(),
                payload.csvContent(),
                payload.actorId());
    }
}
