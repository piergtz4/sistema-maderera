CREATE TABLE usuario_totp (
    usuario_id BIGINT NOT NULL,
    secreto_cifrado VARBINARY(128) NOT NULL,
    ultimo_paso BIGINT NOT NULL,
    PRIMARY KEY (usuario_id),
    CONSTRAINT fk_usuario_totp_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios(id) ON DELETE CASCADE
);
