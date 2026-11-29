package io.github.obmepplataforma.simulado;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class CalendarioSimulado {
    static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    @Bean
    Clock relogioSimulado() { return Clock.system(FUSO); }
}
