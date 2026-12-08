package org.codenbug.messagedispatcher.capacity;

import static org.assertj.core.api.Assertions.*;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

class CapacityLevelTest {

	private final CapacityProperties.Metric cpu =
		new CapacityProperties.Metric("q", List.of(0.5, 0.65, 0.8, 0.9));

	@Test
	void 경계값으로_5단계를_나눈다() {
		assertThat(cpu.levelOf(0.1)).isEqualTo(1);
		assertThat(cpu.levelOf(0.5)).isEqualTo(2);
		assertThat(cpu.levelOf(0.7)).isEqualTo(3);
		assertThat(cpu.levelOf(0.85)).isEqualTo(4);
		assertThat(cpu.levelOf(0.95)).isEqualTo(5);
	}

	@Test
	void 단계별_승격_인원() {
		CapacityProperties props = new CapacityProperties("http://x", Duration.ofMillis(300),
			Map.of("cpu", cpu), List.of(200, 100, 50, 20, 0), 4);
		assertThat(props.batchSizeOf(1)).isEqualTo(200);
		assertThat(props.batchSizeOf(5)).isZero();
	}

	@Test
	void 잘못된_설정은_기동_시_실패() {
		assertThatThrownBy(() -> new CapacityProperties("http://x", Duration.ofMillis(300),
			Map.of("cpu", cpu), List.of(200, 100), 4)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void Prometheus_응답_파싱() throws Exception {
		ObjectMapper om = new ObjectMapper();
		String ok = "{\"status\":\"success\",\"data\":{\"result\":[{\"metric\":{},\"value\":[1,\"0.42\"]}]}}";
		String nan = "{\"status\":\"success\",\"data\":{\"result\":[{\"metric\":{},\"value\":[1,\"NaN\"]}]}}";
		String empty = "{\"status\":\"success\",\"data\":{\"result\":[]}}";

		assertThat(MainServerCapacityMonitor.parseValue(om.readTree(ok), "q")).isEqualTo(0.42);
		assertThat(MainServerCapacityMonitor.parseValue(om.readTree(nan), "q")).isZero();
		assertThatThrownBy(() -> MainServerCapacityMonitor.parseValue(om.readTree(empty), "q"))
			.isInstanceOf(IllegalStateException.class);
	}
}
