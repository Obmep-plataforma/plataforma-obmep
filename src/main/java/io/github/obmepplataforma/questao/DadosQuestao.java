package io.github.obmepplataforma.questao;

import jakarta.validation.constraints.*;
import java.util.List;

record DadosQuestao(
    @NotNull(message = "Informe o ano da prova.")
    @Min(value = 1000, message = "Informe um ano com quatro dígitos.")
    @Max(value = 9999, message = "Informe um ano com quatro dígitos.") Integer ano,
    @NotNull(message = "Selecione a fase de origem.")
    @Min(value = 1, message = "Selecione a primeira fase.")
    @Max(value = 1, message = "O acervo aceita questões objetivas da primeira fase.") Integer fase,
    @NotNull(message = "Selecione o nível da prova.")
    @Min(value = 1, message = "Selecione um nível de 1 a 3.")
    @Max(value = 3, message = "Selecione um nível de 1 a 3.") Integer nivel,
    @NotNull(message = "Informe o número original.")
    @Min(value = 1, message = "O número original deve ser positivo.")
    @Max(value = 32767, message = "O número original excede o limite.") Integer numero,
    @NotNull(message = "Selecione a dificuldade.") Dificuldade dificuldade,
    @NotBlank(message = "Selecione o gabarito.")
    @Pattern(regexp = "[A-E]", message = "Selecione uma alternativa de A a E.") String gabarito,
    @NotEmpty(message = "Selecione ao menos um tema ativo.") List<@Positive Long> temas
) {}
