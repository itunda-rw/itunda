-- Places and corrections people send from itunda Maps. Nothing is public until an admin approves it.
CREATE TABLE map_place_contributions (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    category VARCHAR(32) NOT NULL,
    name VARCHAR(120) NOT NULL,
    replaces_name VARCHAR(120) NULL,
    latitude DOUBLE NOT NULL,
    longitude DOUBLE NOT NULL,
    phone VARCHAR(40) NULL,
    opening_hours VARCHAR(120) NULL,
    website VARCHAR(200) NULL,
    note VARCHAR(500) NULL,
    status VARCHAR(16) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    reviewed_by_user_id VARCHAR(64) NULL,
    reviewed_at DATETIME(6) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    INDEX idx_map_contrib_status (status, created_at),
    INDEX idx_map_contrib_user (user_id, status)
);
