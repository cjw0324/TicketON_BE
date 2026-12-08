package org.codenbug.messagedispatcher.capacity;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 메인 서버 부하 단계 설정 (application.yml의 capacity.*).
 *
 * @param prometheusUrl Prometheus 주소 (예: http://prometheus:9090)
 * @param timeout       Prometheus 질의 타임아웃
 * @param metrics       지표 이름 → (PromQL, 단계 경계값 4개). 값이 경계값 이상이면 다음 단계로 올라간다
 * @param batchSizes    단계 1~5별 틱당 승격 인원 (5개)
 * @param fallbackLevel Prometheus 조회 실패 시 적용할 단계
 */
@ConfigurationProperties("capacity")
public record CapacityProperties(
	String prometheusUrl,
	Duration timeout,
	Map<String, Metric> metrics,
	List<Integer> batchSizes,
	int fallbackLevel
) {
	public static final int LEVELS = 5;

	public CapacityProperties {
		if (batchSizes == null || batchSizes.size() != LEVELS) {
			throw new IllegalArgumentException("capacity.batch-sizes는 5개여야 합니다.");
		}
		if (fallbackLevel < 1 || fallbackLevel > LEVELS) {
			throw new IllegalArgumentException("capacity.fallback-level은 1~5여야 합니다.");
		}
		metrics.forEach((name, m) -> {
			if (m.thresholds() == null || m.thresholds().size() != LEVELS - 1) {
				throw new IllegalArgumentException("capacity.metrics." + name + ".thresholds는 4개여야 합니다.");
			}
		});
	}

	public record Metric(String query, List<Double> thresholds) {

		/** 값 → 단계(1~5). 경계값은 오름차순이어야 한다. */
		public int levelOf(double value) {
			int level = 1;
			for (double t : thresholds) {
				if (value >= t) {
					level++;
				}
			}
			return level;
		}
	}

	public int batchSizeOf(int level) {
		return batchSizes.get(level - 1);
	}
}
