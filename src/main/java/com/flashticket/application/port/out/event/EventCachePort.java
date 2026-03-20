package com.flashticket.application.port.out.event;

import com.flashticket.domain.event.Event;
import java.util.Optional;

/**
 * Event 캐시 아웃바운드 포트.
 *
 * <p>이벤트 상세 조회의 캐싱을 추상화한다. Cache-Aside 패턴에서 서비스 계층이 이 포트를 통해 캐시를 조회·저장·무효화한다.
 */
public interface EventCachePort {

  /**
   * 캐시에서 이벤트를 조회한다.
   *
   * @param id 이벤트 ID
   * @return 캐시된 이벤트, 없으면 빈 Optional
   */
  Optional<Event> findById(Long id);

  /**
   * 이벤트를 캐시에 저장한다.
   *
   * @param event 저장할 이벤트
   */
  void put(Event event);

  /**
   * 캐시에서 이벤트를 제거한다.
   *
   * @param id 제거할 이벤트 ID
   */
  void evict(Long id);
}
