// 启用 Spring 定时调度，带 @Scheduled 的后台扫描方法由此获得执行机会，例如 ReportWorker.tick。
package io.github.jzcool666.videodesk.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class SchedulingConfig {}
