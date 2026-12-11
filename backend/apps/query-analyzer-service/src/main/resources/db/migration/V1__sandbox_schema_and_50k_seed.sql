CREATE SCHEMA IF NOT EXISTS ql_sandbox AUTHORIZATION querylandia_owner;

CREATE TABLE ql_sandbox.customers (
    id         INT PRIMARY KEY,
    full_name  VARCHAR(120) NOT NULL,
    tier       VARCHAR(20)  NOT NULL,
    created_at TIMESTAMP    NOT NULL
);

CREATE TABLE ql_sandbox.orders (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id  INT            NOT NULL,
    status       VARCHAR(20)    NOT NULL,
    region       VARCHAR(20)    NOT NULL,
    created_at   TIMESTAMP      NOT NULL,
    total_amount NUMERIC(10, 2) NOT NULL,
    notes        TEXT           NOT NULL
);

-- Deterministic seed: 2,000 customers + 50,000 orders (~600-700 8KB heap pages)
SELECT setseed(0.42);

INSERT INTO ql_sandbox.customers (id, full_name, tier, created_at)
SELECT g,
       'Cliente ' || lpad(g::text, 4, '0'),
       CASE WHEN g % 10 = 0 THEN 'VIP' ELSE 'STANDARD' END,
       TIMESTAMP '2022-01-01 00:00:00' + ((g % 1000) * INTERVAL '1 day')
FROM generate_series(1, 2000) AS g;

INSERT INTO ql_sandbox.orders (customer_id, status, region, created_at, total_amount, notes)
SELECT 1 + floor(random() * 2000)::int,
       CASE
           WHEN r < 0.88 THEN 'PAID'
           WHEN r < 0.96 THEN 'SHIPPED'
           WHEN r < 0.99 THEN 'CANCELLED'
           ELSE 'PENDING'
       END,
       (ARRAY['AR', 'BR', 'CL', 'MX', 'US'])[1 + floor(random() * 5)::int],
       TIMESTAMP '2023-01-01 00:00:00' + (random() * INTERVAL '1095 days'),
       round((15 + random() * 985)::numeric, 2),
       'Pedido sandbox ' || lpad(gs::text, 6, '0') || ' - payload real ~60B para simular I/O en paginas 8KB'
FROM (
    SELECT gs, random() AS r
    FROM generate_series(1, 50000) AS gs
) AS src;

-- Baseline indexes: 1 date index (bypassed by EXTRACT in Challenge 1) + 1 reversed-prefix trap index (Challenge 2)
CREATE INDEX idx_orders_created_at ON ql_sandbox.orders (created_at);
CREATE INDEX idx_orders_region_customer ON ql_sandbox.orders (region, customer_id);

-- Grant read-only select to querylandia_ro
GRANT USAGE ON SCHEMA ql_sandbox TO querylandia_ro;
GRANT SELECT ON ALL TABLES IN SCHEMA ql_sandbox TO querylandia_ro;
ALTER DEFAULT PRIVILEGES FOR ROLE querylandia_owner IN SCHEMA ql_sandbox GRANT SELECT ON TABLES TO querylandia_ro;

ANALYZE ql_sandbox.customers;
ANALYZE ql_sandbox.orders;
