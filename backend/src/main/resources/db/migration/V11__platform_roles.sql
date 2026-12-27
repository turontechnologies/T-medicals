/* Platform roles get IDs from a sequence (contract §16.8). V1 seeds PR-01 to PR-04, so new roles start at PR-05. */
CREATE SEQUENCE seq_platform_role AS BIGINT START WITH 5 INCREMENT BY 1;
