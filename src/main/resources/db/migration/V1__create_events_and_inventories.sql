CREATE TABLE events (
    id          BIGINT                      NOT NULL,
    title       VARCHAR(255)                NOT NULL,
    description TEXT,
    start_at    TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    end_at      TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    status      VARCHAR(255)                NOT NULL,
    CONSTRAINT pk_events PRIMARY KEY (id),
    CONSTRAINT ck_events_period CHECK (end_at > start_at)
);

CREATE TABLE inventories (
    id                 BIGINT       NOT NULL,
    event_id           BIGINT       NOT NULL,
    seat_category      VARCHAR(255) NOT NULL,
    total_quantity     INTEGER      NOT NULL,
    remaining_quantity INTEGER      NOT NULL,
    CONSTRAINT pk_inventories PRIMARY KEY (id),
    CONSTRAINT uk_inventories_event_seat UNIQUE (event_id, seat_category),
    CONSTRAINT ck_inventories_total_quantity CHECK (total_quantity >= 0),
    CONSTRAINT ck_inventories_remaining_quantity
        CHECK (remaining_quantity >= 0 AND remaining_quantity <= total_quantity)
);
