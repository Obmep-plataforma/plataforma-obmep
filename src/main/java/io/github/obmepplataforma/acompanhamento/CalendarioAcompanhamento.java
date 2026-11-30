package io.github.obmepplataforma.acompanhamento;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class CalendarioAcompanhamento {
    static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    @Bean
    Clock relogioAcompanhamento() { return Clock.system(FUSO); }
}
