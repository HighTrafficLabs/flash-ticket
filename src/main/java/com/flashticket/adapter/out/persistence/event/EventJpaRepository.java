package com.flashticket.adapter.out.persistence.event;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Event JPA 리포지토리.
 *
 * <p>순수 JPA 접근을 캡슐화하고, 애플리케이션 계층에서는 포트 인터페이스를 통해 접근한다.
 */
public interface EventJpaRepository extends JpaRepository<EventJpaEntity, Long> {}
