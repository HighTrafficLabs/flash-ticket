package com.flashticket.application.port.out.event;

import com.flashticket.domain.event.Event;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Event 도메인에 대한 영속성 포트.
 *
 * <p>도메인 계층은 이 포트를 통해서만 이벤트를 저장·조회한다.
 */
public interface EventRepositoryPort {

  /**
   * 이벤트를 저장한다.
   *
   * @param event 저장할 이벤트
   * @return 저장된 이벤트
   */
  Event save(Event event);

  /**
   * ID로 이벤트를 조회한다.
   *
   * @param id 이벤트 ID
   * @return 이벤트, 없으면 빈 Optional
   */
  Optional<Event> findById(Long id);

  /**
   * 이벤트를 페이지 단위로 조회한다.
   *
   * @param pageable 페이지 정보
   * @return 이벤트 페이지
   */
  Page<Event> findAll(Pageable pageable);
}
