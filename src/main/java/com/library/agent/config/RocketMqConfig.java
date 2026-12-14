package com.library.agent.config;

import org.apache.rocketmq.client.exception.MQClientException;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RocketMQ 生产者配置。
 *
 * <p>library.mq.enabled=false（默认）时整个配置类不加载——
 * 没有 broker 的本地/测试环境照常启动，不因为缺中间件起不来。</p>
 */
@Configuration
@ConditionalOnProperty(prefix = "library.mq", name = "enabled", havingValue = "true")
public class RocketMqConfig {

    @Bean(destroyMethod = "shutdown")
    public DefaultMQProducer ticketEventProducer(
            @Value("${library.mq.producer-group:ticket-agent-producer}") String group,
            @Value("${library.mq.name-server:127.0.0.1:9876}") String nameServer) throws MQClientException {
        DefaultMQProducer producer = new DefaultMQProducer(group);
        producer.setNamesrvAddr(nameServer);
        producer.start();
        return producer;
    }
}
