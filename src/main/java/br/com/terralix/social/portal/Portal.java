package br.com.terralix.social.portal;

/** Um bloco de um terreno que leva a outro terreno. */
public record Portal(long id, long claim, long target, int x, int y, int z) {
}
