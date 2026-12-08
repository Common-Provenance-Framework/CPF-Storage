package org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j;

import static org.commonprovenance.framework.store.common.composition.Reactor.MONO;

import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.function.Function;

import org.commonprovenance.framework.store.exceptions.ApplicationException;
import org.commonprovenance.framework.store.exceptions.ConflictException;
import org.commonprovenance.framework.store.exceptions.InternalApplicationException;
import org.commonprovenance.framework.store.exceptions.InvalidValueException;
import org.commonprovenance.framework.store.exceptions.NotFoundException;
import org.commonprovenance.framework.store.exceptions.factory.ApplicationExceptionFactory;
import org.commonprovenance.framework.store.model.Document;
import org.commonprovenance.framework.store.model.Token;
import org.commonprovenance.framework.store.model.TrustedParty;
import org.commonprovenance.framework.store.model.factory.TokenFactory;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.TokenRepository;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.model.factory.TokenNodeFactory;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j.client.TokenNeo4jRepositoryClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import io.vavr.control.Either;
import reactor.core.publisher.Mono;

@Repository
public class TokenNeo4jRepository implements TokenRepository {
  private final String LOG_PREFIX = "TokenNeo4jRepository: ";
  private static final Logger LOGGER = LoggerFactory.getLogger(TokenNeo4jRepository.class);

  private final TokenNeo4jRepositoryClient client;

  public TokenNeo4jRepository(TokenNeo4jRepositoryClient client) {
    this.client = client;
  }

  @Override
  public Mono<Void> save(Token token) {
    return Mono.just(token)
        .map(TokenNodeFactory::build)
        .flatMap(client::save)
        .then()
        .doOnSuccess(_ -> LOGGER.trace(LOG_PREFIX + "Token was saved to the database."))
        .doOnError(throwable -> LOGGER.error(LOG_PREFIX + "Failed to save token to the database.\n" + throwable.getMessage()))
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(new InternalApplicationException("Failed to save token to the database.")));
  }

  @Override
  public Mono<Token> getTokenByDocumentIdentifier(String documentIdentifier) {
    return Mono.just(documentIdentifier)
        .flatMap(this::getTokenIdByDocumentIdentifier)
        .flatMap(client::findById)
        .switchIfEmpty(Mono.error(() -> new NotFoundException("Token for document with identifier '" + documentIdentifier + "' was not found.")))
        .flatMap(MONO.liftEffectToMono(TokenFactory::buildWithRelations))
        .doOnSuccess(_ -> LOGGER.trace(LOG_PREFIX + "Found token for document with identifier '"
            + documentIdentifier
            + "'."))
        .doOnError(throwable -> {
          if (throwable instanceof NotFoundException notFound)
            LOGGER.trace(LOG_PREFIX + notFound.getMessage());
          else
            LOGGER.error(LOG_PREFIX + "Failed to find token for document with identifier '"
                + documentIdentifier + "'.\n"
                + throwable.getMessage());
        })
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(
            new InternalApplicationException("Failed to find token for document with identifier '" + documentIdentifier + "'.")));
  }

  @Override
  public Mono<String> getTokenIdByDocumentIdentifier(String documentIdentifier) {
    return Mono.just(documentIdentifier)
        .flatMapMany(client::findTokenIdsByDocumentIdentifier)
        .single()
        .onErrorMap(
            NoSuchElementException.class,
            _ -> new NotFoundException("Token ID for document with identifier '" + documentIdentifier + "' was not found."))
        .onErrorMap(
            IndexOutOfBoundsException.class,
            _ -> new ConflictException("More than one token ID was found for document with identifier '" + documentIdentifier + "'."))
        .doOnSuccess(_ -> LOGGER.trace(LOG_PREFIX + "Found token ID for document with identifier '"
            + documentIdentifier
            + "'."))
        .doOnError(throwable -> {
          if (throwable instanceof NotFoundException notFound)
            LOGGER.trace(LOG_PREFIX + notFound.getMessage());
          else
            LOGGER.error(LOG_PREFIX + "Failed to find token ID for document with identifier '"
                + documentIdentifier + "'.\n"
                + throwable.getMessage());
        })
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(
            new InternalApplicationException("Failed to find token ID for document with identifier '" + documentIdentifier + "'.")));
  }

  @Override
  public Function<Document, Mono<Void>> connectWasIssuedBy(Optional<TrustedParty> maybeTrustedParty) {
    return (Document document) -> MONO.combineM(
        MONO.fromEither(Either.<ApplicationException, Document> right(document)
            .flatMap(Document::getIdentifier))
            .flatMap(this::getTokenIdByDocumentIdentifier),
        Mono.justOrEmpty(maybeTrustedParty)
            .switchIfEmpty(Mono.error(() -> new InvalidValueException("Trusted party was not specified.")))
            .map(TrustedParty::getId),
        this.client::createWasIssuedByRelationship)
        .then()
        .doOnSuccess(_ -> LOGGER.trace(LOG_PREFIX + "Connected token to trusted party."))
        .doOnError(throwable -> LOGGER.error(LOG_PREFIX + "Failed to connect token to trusted party.\n"
            + throwable.getMessage()))
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(
            new InternalApplicationException("Failed to connect token to trusted party.")));

  }

}
