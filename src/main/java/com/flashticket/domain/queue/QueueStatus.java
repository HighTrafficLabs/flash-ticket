package com.flashticket.domain.queue;

/** 대기열 항목의 상태. */
public enum QueueStatus {
  WAITING, // 대기 중
  ELIGIBLE, // 통과됨 (구매 가능)
  EXPIRED // 만료됨 (시간 초과로 통과 자격 상실)
}
