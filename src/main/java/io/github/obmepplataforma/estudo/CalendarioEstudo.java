package io.github.obmepplataforma.estudo;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class CalendarioEstudo {
    @Bean
    Clock relogioEstudo() { return Clock.system(Semana.FUSO); }
}
