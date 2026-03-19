package com.flashticket.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * 통합 테스트 메타 어노테이션.
 *
 * <p>Testcontainers(PostgreSQL)를 자동으로 기동하고, 통합 테스트 프로파일을 활성화한다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@ActiveProfiles("integration-test")
@Import(TestcontainersConfig.class)
public @interface IntegrationTest {}
