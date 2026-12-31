-- 존재하지 않는 이벤트의 재고를 막는다. event_id로 시작하는 유니크 인덱스가 이미 있어 별도 인덱스는 만들지 않는다.
-- 이벤트가 없는 재고 행이 이미 있으면 이 마이그레이션은 실패한다. 어떤 행을 지울지는 사람이 정해야 하므로 여기서 지우지 않는다.
ALTER TABLE inventories
    ADD CONSTRAINT fk_inventories_event FOREIGN KEY (event_id) REFERENCES events (id);
