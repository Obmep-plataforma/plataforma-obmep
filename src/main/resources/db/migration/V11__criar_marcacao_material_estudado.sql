CREATE TABLE material_estudado (
    usuario_id bigint NOT NULL REFERENCES usuario(id),
    material_id bigint NOT NULL REFERENCES material(id),
    PRIMARY KEY (usuario_id, material_id)
);
