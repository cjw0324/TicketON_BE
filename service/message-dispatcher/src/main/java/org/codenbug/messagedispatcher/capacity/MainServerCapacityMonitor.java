package org.codenbug.messagedispatcher.capacity;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;

/**
 * Prometheus HTTP API로 main-server 지표(CPU, 메모리, P99, DB 커넥션 풀)를 조회해
 * 처리 여력을 5단계로 판정한다. 지표 중 가장 나쁜 단계가 전체 단계가 된다.
 */
@Slf4j
@Component
public class MainServerCapacityMonitor {

	private final CapacityProperties props;
	private final RestClient restClient;
	private final AtomicInteger currentLevel = new AtomicInteger();

	public MainServerCapacityMonitor(CapacityProperties props, MeterRegistry registry) {
		this.props = props;
		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(props.timeout());
		factory.setReadTimeout(props.timeout());
		this.restClient = RestClient.builder().baseUrl(props.prometheusUrl()).requestFactory(factory).build();
		currentLevel.set(props.fallbackLevel());
		Gauge.builder("queue_main_server_load_level", currentLevel, AtomicInteger::get)
			.description("main-server 부하 단계 (1=여유 ~ 5=과부하)")
			.register(registry);
	}

	/** 현재 단계(1~5)를 계산한다. 하나라도 조회에 실패하면 fallbackLevel. */
	public int currentLevel() {
		Map<String, Double> values = new LinkedHashMap<>();
		int level = 1;
		try {
			for (Map.Entry<String, CapacityProperties.Metric> e : props.metrics().entrySet()) {
				double v = query(e.getValue().query());
				values.put(e.getKey(), v);
				level = Math.max(level, e.getValue().levelOf(v));
			}
		} catch (Exception ex) {
			log.warn("Prometheus 조회 실패 → fallback 단계 {} 적용: {}", props.fallbackLevel(), ex.getMessage());
			level = props.fallbackLevel();
		}
		log.debug("main-server 지표 {} → 단계 {}", values, level);
		currentLevel.set(level);
		return level;
	}

	/** instant query 결과의 첫 샘플 값. 결과가 비면 대상이 내려간 것으로 보고 예외. */
	double query(String promql) {
		JsonNode body = restClient.get()
			.uri(b -> b.path("/api/v1/query").queryParam("query", "{q}").build(promql))
			.retrieve()
			.body(JsonNode.class);
		return parseValue(body, promql);
	}

	static double parseValue(JsonNode body, String promql) {
		if (body == null || !"success".equals(body.path("status").asText())) {
			throw new IllegalStateException("query failed: " + promql);
		}
		JsonNode result = body.path("data").path("result");
		if (!result.isArray() || result.isEmpty()) {
			throw new IllegalStateException("no data: " + promql);
		}
		double v = Double.parseDouble(result.get(0).path("value").get(1).asText());
		// 요청이 없을 때 histogram_quantile은 NaN → 부하 없음으로 본다
		return Double.isNaN(v) ? 0.0 : v;
	}
}
