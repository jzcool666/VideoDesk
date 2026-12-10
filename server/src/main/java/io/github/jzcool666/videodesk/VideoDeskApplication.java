// Spring Boot 从 main 启动，扫描本包及子包中的组件。
// 跟一次网页请求时，可从对应业务包的 Controller 继续读。
package io.github.jzcool666.videodesk;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;

@SpringBootApplication
@MapperScan("io.github.jzcool666.videodesk.mapper")
public class VideoDeskApplication {

	public static void main(String[] args) {
		//使用 Builder 模式，强制指定为 SERVLET Web 应用
		//这能彻底防止它找不到 Web 服务器
		new SpringApplicationBuilder(VideoDeskApplication.class)
				.web(WebApplicationType.SERVLET)
				.run(args);
	}
}
