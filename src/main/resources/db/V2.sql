-- Version 2: the teams each person follows. One row per user and team, so a team cannot be starred twice.
-- Deleting a user deletes their rows too.

CREATE TABLE favorite_team (
    user_id BIGINT      NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    team    VARCHAR(20) NOT NULL,
    PRIMARY KEY (user_id, team)
);
