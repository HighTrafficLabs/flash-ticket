package com.flashticket.adapter.out.redis;

import io.lettuce.core.ClientOptions.DisconnectedBehavior;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Redis 클라이언트(Lettuce) 설정. */
@Configuration(proxyBeanMethods = false)
public class RedisClientConfig {

  /**
   * 연결이 끊기면 응답을 기다리던 명령과 새 명령을 바로 실패시킨다. 재연결은 그대로 자동으로 한다.
   *
   * <p>기본 설정의 Lettuce는 응답을 받지 못한 명령을 재연결 후 다시 보낸다. 이미 실행된 진입 스크립트가 한 번 더 실행되면, 한 번만 요청한 사용자가 중복 진입
   * 응답을 받는다. {@code replayFilter}로는 막을 수 없다. 연결이 끊긴 동안 새로 요청한 명령만 거르고, 이미 보낸 명령은 거르지 않는다(6.8.2에서
   * 확인).
   *
   * <p>Boot가 만든 옵션 빌더에 더하므로 타임아웃 설정은 그대로 유지된다.
   */
  @Bean
  LettuceClientOptionsBuilderCustomizer rejectCommandsWhileDisconnected() {
    return options -> options.disconnectedBehavior(DisconnectedBehavior.REJECT_COMMANDS);
  }
}
