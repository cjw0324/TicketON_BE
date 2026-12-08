package org.codeNbug.queueserver.external.redis;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

/**
 * 대기열 Redis 키 (message-dispatcher의 RedisConfig와 이름이 같아야 한다)
 */
@Configuration
public class RedisConfig {

	// 대기열 ZSet: WAITING:{eventId}, member = userId, score = 등록 순번
	public static final String WAITING_QUEUE_KEY_NAME = "WAITING";
	// 마지막 폴링 시각 ZSet: WAITING_HEARTBEAT:{eventId}, member = userId, score = epoch ms
	public static final String WAITING_HEARTBEAT_KEY_NAME = "WAITING_HEARTBEAT";
	// eventId별 등록 순번 증가값 Hash
	public static final String WAITING_QUEUE_IDX_KEY_NAME = "WAITING_QUEUE_IDX";
	// eventId별 남은 입장 슬롯 Hash
	public static final String ENTRY_QUEUE_COUNT_KEY_NAME = "ENTRY_QUEUE_COUNT";
	// 승격된 사용자 Hash: userId → eventId
	public static final String ENTRY_TOKEN_STORAGE_KEY_NAME = "ENTRY_TOKEN";

	@Bean
	@Qualifier("pubSubConnectionFactory")
	public LettuceConnectionFactory redisPubSubConnectionFactory(
		@Value("${spring.data.redis.host}") String host, @Value("${spring.data.redis.port}") int port
	) {

		LettuceConnectionFactory factory = new LettuceConnectionFactory(host, port);
		factory.afterPropertiesSet();
		return factory;
	}

	@Bean
	public RedisTemplate<String, Object> basicRedisTemplate(RedisConnectionFactory redisConnectionFactory) {
		RedisTemplate<String, Object> redisTemplate = new RedisTemplate<>();
		StringRedisSerializer keySerializer = new StringRedisSerializer();
		// 메시지 필드와 값은 JSON
		GenericJackson2JsonRedisSerializer jsonSerializer =
			new GenericJackson2JsonRedisSerializer();

		redisTemplate.setConnectionFactory(redisConnectionFactory);
		redisTemplate.setKeySerializer(keySerializer);
		redisTemplate.setHashKeySerializer(keySerializer);
		redisTemplate.setHashValueSerializer(jsonSerializer);
		redisTemplate.setValueSerializer(jsonSerializer);
		redisTemplate.afterPropertiesSet();

		return redisTemplate;
	}
}
