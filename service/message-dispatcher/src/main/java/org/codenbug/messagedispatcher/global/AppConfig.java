package org.codenbug.messagedispatcher.global;

import org.codenbug.messagedispatcher.capacity.CapacityProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(CapacityProperties.class)
public class AppConfig {
}
