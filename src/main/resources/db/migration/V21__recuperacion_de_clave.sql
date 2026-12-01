CREATE TABLE recuperaciones_clave (
    usuario_id BIGINT NOT NULL,
    huella_token VARCHAR(64) NOT NULL,
    huella_cuenta VARCHAR(64) NOT NULL,
    solicitado_en TIMESTAMP(6) NOT NULL,
    vence_en TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (usuario_id),
    CONSTRAINT uk_recuperacion_clave_token UNIQUE (huella_token),
    CONSTRAINT fk_recuperacion_clave_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios(id) ON DELETE CASCADE
);
