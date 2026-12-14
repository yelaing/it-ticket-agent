package com.library.agent.event;

import java.time.LocalDateTime;

/** 工单状态变更事件。由 TicketTool 在升级 / 解决成功后发布，交给异步通知链路消费。 */
public record TicketStatusChangedEvent(String ticketNo,
                                       String action,
                                       String operator,
                                       String detail,
                                       LocalDateTime occurredAt) {
}
