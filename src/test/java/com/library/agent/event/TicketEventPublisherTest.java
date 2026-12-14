package com.library.agent.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

@DisplayName("工单事件发布器测试")
class TicketEventPublisherTest {

    @Test
    @DisplayName("发布的状态变更事件携带正确的工单字段")
    void publishStatusChanged_shouldPublishEventWithPayload() {
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        TicketEventPublisher publisher = new TicketEventPublisher(events);

        publisher.publishStatusChanged("IT-2026-000001", "ESCALATE", "张三", "影响扩大");

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(events).publishEvent(captor.capture());
        TicketStatusChangedEvent event = (TicketStatusChangedEvent) captor.getValue();
        assertEquals("IT-2026-000001", event.ticketNo());
        assertEquals("ESCALATE", event.action());
        assertEquals("张三", event.operator());
        assertEquals("影响扩大", event.detail());
        assertNotNull(event.occurredAt());
    }
}
