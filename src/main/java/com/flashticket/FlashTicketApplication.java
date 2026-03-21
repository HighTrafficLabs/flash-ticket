package com.flashticket;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Flash Ticket 애플리케이션의 엔트리 포인트. */
@SpringBootApplication
@EnableScheduling
public class FlashTicketApplication {

  /**
   * Spring Boot 애플리케이션을 기동한다.
   *
   * @param args 커맨드 라인 인자
   */
  public static void main(String[] args) {
    SpringApplication.run(FlashTicketApplication.class, args);
  }
}
