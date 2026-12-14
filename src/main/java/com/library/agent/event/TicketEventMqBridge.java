package com.library.agent.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.common.message.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 把 Spring 事件转成 RocketMQ 消息。
 *
 * <p>仅当 library.mq.enabled=true（生产者 Bean 已创建）时加载。
 * 发送失败只记日志不抛异常——通知是旁路能力，不能反向阻断主流程；
 * 生产上可结合本地消息表（outbox）补发。</p>
 */
@Component
@ConditionalOnProperty(prefix = "library.mq", name = "enabled", havingValue = "true")
public class TicketEventMqBridge {

    private static final Logger log = LoggerFactory.getLogger(TicketEventMqBridge.class);

    private final DefaultMQProducer producer;
    private final String topic;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public TicketEventMqBridge(DefaultMQProducer producer,
                               @Value("${library.mq.topic:ticket-status-topic}") String topic) {
        this.producer = producer;
        this.topic = topic;
    }

    @EventListener
    public void onStatusChanged(TicketStatusChangedEvent event) {
        try {
            Message message = new Message(topic, event.action(),
                    objectMapper.writeValueAsBytes(event));
            message.setKeys(event.ticketNo() + ":" + event.action());
            producer.send(message);
            log.info("已发布工单事件: ticketNo={}, action={}", event.ticketNo(), event.action());
        } catch (Exception e) {
            log.warn("发布工单事件失败: ticketNo={}, error={}", event.ticketNo(), e.getMessage());
        }
    }
}
