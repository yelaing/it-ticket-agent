package com.library.agent.event;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.common.message.MessageExt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 工单状态变更事件消费者。
 *
 * <p>消费幂等：以 {@code ticket:evt:{keys}} 做 Redis SETNX 去重，
 * RocketMQ 是至少一次投递语义，重复消息第二次直接跳过；
 * 处理失败时先删去重键再返回 RECONSUME_LATER，让重投能再次处理。</p>
 */
@Component
@ConditionalOnProperty(prefix = "library.mq", name = "enabled", havingValue = "true")
public class TicketEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(TicketEventConsumer.class);
    private static final String DEDUP_PREFIX = "ticket:evt:";
    private static final Duration DEDUP_TTL = Duration.ofHours(24);

    private final StringRedisTemplate redis;
    private final String nameServer;
    private final String topic;
    private final String group;
    private DefaultMQPushConsumer consumer;

    public TicketEventConsumer(StringRedisTemplate redis,
                               @Value("${library.mq.name-server:127.0.0.1:9876}") String nameServer,
                               @Value("${library.mq.topic:ticket-status-topic}") String topic,
                               @Value("${library.mq.consumer-group:ticket-notify-consumer}") String group) {
        this.redis = redis;
        this.nameServer = nameServer;
        this.topic = topic;
        this.group = group;
    }

    @PostConstruct
    public void start() throws Exception {
        consumer = new DefaultMQPushConsumer(group);
        consumer.setNamesrvAddr(nameServer);
        consumer.subscribe(topic, "*");
        consumer.registerMessageListener((MessageListenerConcurrently) (msgs, context) -> {
            for (MessageExt msg : msgs) {
                String body = new String(msg.getBody(), StandardCharsets.UTF_8);
                String dedupKey = DEDUP_PREFIX + msg.getKeys();
                Boolean first = redis.opsForValue().setIfAbsent(dedupKey, "1", DEDUP_TTL);
                if (Boolean.FALSE.equals(first)) {
                    log.info("重复事件，跳过: {}", dedupKey);
                    continue;
                }
                try {
                    notifyTarget(body);
                } catch (RuntimeException e) {
                    redis.delete(dedupKey);
                    log.warn("处理工单事件失败，等待重试: {}", e.getMessage());
                    return ConsumeConcurrentlyStatus.RECONSUME_LATER;
                }
            }
            return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
        });
        consumer.start();
        log.info("工单事件消费者已启动: topic={}, group={}", topic, group);
    }

    @PreDestroy
    public void stop() {
        if (consumer != null) {
            consumer.shutdown();
        }
    }

    /** 真实通知渠道（IM / 邮件 / 上游系统回调）的接入点；当前只记录。 */
    private void notifyTarget(String body) {
        log.info("收到工单状态变更事件: {}", body);
    }
}
