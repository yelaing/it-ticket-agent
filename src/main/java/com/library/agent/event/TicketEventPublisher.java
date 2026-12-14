package com.library.agent.event;

import java.time.LocalDateTime;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 工单事件发布口。
 *
 * <p>TicketTool 只依赖这个类，不直接依赖 MQ——换 RocketMQ / Kafka 时只改监听端，
 * 工具层和事务边界都不用动。事件在事务提交后发布（TicketTool 在 transactionTemplate
 * 返回之后调用），避免"业务回滚了消息却发出去"。</p>
 */
@Component
public class TicketEventPublisher {

    private final ApplicationEventPublisher events;

    public TicketEventPublisher(ApplicationEventPublisher events) {
        this.events = events;
    }

    public void publishStatusChanged(String ticketNo, String action, String operator, String detail) {
        events.publishEvent(new TicketStatusChangedEvent(ticketNo, action, operator, detail,
                LocalDateTime.now()));
    }
}
