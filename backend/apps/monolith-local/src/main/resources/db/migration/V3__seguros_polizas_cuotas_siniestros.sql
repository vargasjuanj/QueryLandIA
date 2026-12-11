-- Realistic insurance domain dataset (10,000 polizas, 60,000 cuotas, ~3,333 siniestros)
CREATE TABLE ql_sandbox.polizas (
    poliza_id     INT         PRIMARY KEY,
    cliente_dni   INT         NOT NULL,
    ramo          VARCHAR(15) NOT NULL,
    sucursal      VARCHAR(20) NOT NULL,
    estado        VARCHAR(10) NOT NULL,
    fecha_emision INT         NOT NULL
);

CREATE TABLE ql_sandbox.cuotas (
    cuota_id          INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    poliza_id         INT            NOT NULL REFERENCES ql_sandbox.polizas(poliza_id),
    nro_cuota         INT            NOT NULL,
    fecha_vencimiento INT            NOT NULL,
    importe           NUMERIC(12, 2) NOT NULL,
    pagada            CHAR(1)        NOT NULL
);

CREATE TABLE ql_sandbox.siniestros (
    siniestro_id     INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    poliza_id        INT            NOT NULL REFERENCES ql_sandbox.polizas(poliza_id),
    fecha_ocurrencia INT            NOT NULL,
    monto_reclamado  NUMERIC(12, 2) NOT NULL,
    estado           VARCHAR(10)    NOT NULL
);

INSERT INTO ql_sandbox.polizas (poliza_id, cliente_dni, ramo, sucursal, estado, fecha_emision)
SELECT g,
       25000000 + g * 13,
       CASE g % 4
           WHEN 0 THEN 'AUTO'
           WHEN 1 THEN 'MOTO'
           WHEN 2 THEN 'HOGAR'
           ELSE 'VIDA'
       END,
       (ARRAY['MENDOZA','CORDOBA','SAN_JUAN','ROSARIO','CABA','SALTA','TUCUMAN','NEUQUEN','SANTA_FE','MAR_DEL_PLATA','LA_PLATA','BAHIA_BLANCA','PARANA','RESISTENCIA','POSADAS','SAN_LUIS','JUJUY'])[1 + (g % 17)],
       CASE WHEN g % 20 = 0 THEN 'ANULADA' ELSE 'VIGENTE' END,
       to_char(DATE '2025-01-01' + ((g * 7) % 730), 'YYYYMMDD')::int
FROM generate_series(1, 10000) AS g;

INSERT INTO ql_sandbox.cuotas (poliza_id, nro_cuota, fecha_vencimiento, importe, pagada)
SELECT p.poliza_id,
       c.nro,
       to_char(DATE '2026-01-10' + ((c.nro - 1) * INTERVAL '1 month'), 'YYYYMMDD')::int,
       (15000 + ((p.poliza_id * 137 + c.nro * 500) % 25000))::numeric(12, 2),
       CASE WHEN c.nro = 6 OR (c.nro >= 4 AND (p.poliza_id % 4) = 0) THEN 'N' ELSE 'S' END
FROM ql_sandbox.polizas p
CROSS JOIN generate_series(1, 6) AS c(nro);

INSERT INTO ql_sandbox.siniestros (poliza_id, fecha_ocurrencia, monto_reclamado, estado)
SELECT p.poliza_id,
       to_char(DATE '2026-01-05' + ((p.poliza_id * 11) % 180), 'YYYYMMDD')::int,
       (80000 + ((p.poliza_id * 1234) % 400000))::numeric(12, 2),
       CASE WHEN p.poliza_id % 2 = 0 THEN 'ABIERTO' ELSE 'CERRADO' END
FROM ql_sandbox.polizas p
WHERE p.poliza_id % 3 = 0;

GRANT SELECT ON ALL TABLES IN SCHEMA ql_sandbox TO querylandia_ro;

ANALYZE ql_sandbox.polizas;
ANALYZE ql_sandbox.cuotas;
ANALYZE ql_sandbox.siniestros;
