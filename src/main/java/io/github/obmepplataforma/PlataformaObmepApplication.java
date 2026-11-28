package io.github.obmepplataforma;

import io.github.obmepplataforma.usuario.Contas;
import java.io.Console;
import java.util.Arrays;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class PlataformaObmepApplication {

	public static void main(String[] args) {
		SpringApplication app = new SpringApplication(PlataformaObmepApplication.class);
		if (!Arrays.asList(args).contains("--criar-professor")) {
			app.run(args);
			return;
		}
		Console terminal = System.console();
		if (terminal == null) {
			throw new IllegalStateException("Execute este comando em um terminal interativo.");
		}
		app.setWebApplicationType(WebApplicationType.NONE);
		try (var contexto = app.run(args)) {
			String login = terminal.readLine("Login do professor: ");
			String nome = terminal.readLine("Nome do professor: ");
			if (login == null || nome == null) return;
			String senha = contexto.getBean(Contas.class).criarProfessor(login.strip(), nome.strip());
			terminal.printf("Senha temporária para entrega ao professor: %s%n", senha);
		}
	}

}
