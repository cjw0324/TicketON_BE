package org.codeNbug.mainserver;

import org.springframework.context.annotation.Configuration;

@Configuration
public class TestConfig {
	// @Bean
	// public ObjectMapper objectMapper() {
	// 	return new ObjectMapper()
	// 		.registerModule(new JavaTimeModule())
	// 		.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
	// }
	//
	// @Container
	// static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
	// 	.withDatabaseName("ticketoneTest")
	// 	.withUsername("test")
	// 	.withPassword("password");
	//
	// static {
	// 	GenericContainer redisContainer = new GenericContainer(DockerImageName.parse("redis:alpine"))
	// 		.withExposedPorts(6379)
	// 		.withReuse(true);
	//
	// 	redisContainer.start();
	// 	System.setProperty("spring.data.redis.host", redisContainer.getHost());
	// 	System.setProperty("spring.data.redis.port", redisContainer.getMappedPort(6379).toString());
	// }
	//
	// @DynamicPropertySource
	// static void postgresProps(DynamicPropertyRegistry registry) {
	// 	registry.add("spring.datasource.url", postgres::getJdbcUrl);
	// 	registry.add("spring.datasource.username", postgres::getUsername);
	// 	registry.add("spring.datasource.password", postgres::getPassword);
	// }
}
