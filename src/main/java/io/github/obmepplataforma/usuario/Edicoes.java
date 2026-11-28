package io.github.obmepplataforma.usuario;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface Edicoes extends JpaRepository<Edicao, Long> {
    List<Edicao> findAllByOrderByAnoDesc();
    boolean existsByAno(Short ano);
}
