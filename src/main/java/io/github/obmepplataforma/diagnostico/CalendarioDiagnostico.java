package io.github.obmepplataforma.diagnostico;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class CalendarioDiagnostico {
    static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    @Bean
    Clock relogioDiagnostico() { return Clock.system(FUSO); }
}
