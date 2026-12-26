-- Hospital settings (contract §13): custom roles get IDs from their own sequence.
CREATE SEQUENCE seq_role AS BIGINT START WITH 1 INCREMENT BY 1;
