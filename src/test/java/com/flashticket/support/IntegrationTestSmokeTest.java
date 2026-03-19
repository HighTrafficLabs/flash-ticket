package com.flashticket.support;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@IntegrationTest
class IntegrationTestSmokeTest {

  @Autowired private DataSource dataSource;

  @Test
  @DisplayName("@IntegrationTest로 PostgreSQL Testcontainer가 기동되고 DataSource가 주입된다")
  void contextLoadsWithPostgres() throws Exception {
    try (var conn = dataSource.getConnection()) {
      String url = conn.getMetaData().getURL();
      assertThat(url).contains("postgresql");

      String dbProduct = conn.getMetaData().getDatabaseProductName();
      assertThat(dbProduct).isEqualToIgnoringCase("PostgreSQL");
    }
  }
}
