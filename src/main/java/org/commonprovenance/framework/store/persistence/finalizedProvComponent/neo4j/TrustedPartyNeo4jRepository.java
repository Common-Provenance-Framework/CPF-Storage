package org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j;

import java.util.NoSuchElementException;

import org.commonprovenance.framework.store.exceptions.ConflictException;
import org.commonprovenance.framework.store.exceptions.InternalApplicationException;
import org.commonprovenance.framework.store.exceptions.NotFoundException;
import org.commonprovenance.framework.store.exceptions.factory.ApplicationExceptionFactory;
import org.commonprovenance.framework.store.model.TrustedParty;
import org.commonprovenance.framework.store.model.factory.TrustedPartyFactory;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.TrustedPartyRepository;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.model.factory.TrustedPartyNodeFactory;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j.client.TrustedPartyNeo4jRepositoryClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import reactor.core.publisher.Mono;

@Repository
public class TrustedPartyNeo4jRepository implements TrustedPartyRepository {
  private final String LOG_PREFIX = "TrustedPartyNeo4jRepository: ";
  private static final Logger LOGGER = LoggerFactory.getLogger(TrustedPartyNeo4jRepository.class);

  private final TrustedPartyNeo4jRepositoryClient client;

  public TrustedPartyNeo4jRepository(
      TrustedPartyNeo4jRepositoryClient trustedPartyClient) {
    this.client = trustedPartyClient;
  }

  @Override
  public Mono<Void> save(TrustedParty trustedParty) {
    return Mono.just(trustedParty)
        .map(TrustedPartyNodeFactory::build)
        .flatMap(client::save)
        .then()
        .doOnSuccess(_ -> LOGGER.trace(LOG_PREFIX + "Trusted party was saved to the database."))
        .doOnError(throwable -> LOGGER.error(LOG_PREFIX + "Failed to save trusted party to the database.\n" + throwable.getMessage()))
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(new InternalApplicationException("Failed to save trusted party to the database.")));
  }

  @Override
  public Mono<TrustedParty> findByName(String name) {
    return client.findIdByName(name)
        .single()
        .onErrorMap(
            NoSuchElementException.class,
            _ -> new NotFoundException("Trusted party with name '" + name + "' was not found."))
        .onErrorMap(
            IndexOutOfBoundsException.class,
            _ -> new ConflictException("More than one trusted party was found with name '" + name + "'."))
        .flatMap(client::findById)
        .switchIfEmpty(Mono.error(() -> new NotFoundException("Trusted party with name '" + name + "' was not found.")))
        .map(TrustedPartyFactory::build)
        .doOnSuccess(_ -> LOGGER.trace(LOG_PREFIX + "Found trusted party with name '" + name + "'."))
        .doOnError(throwable -> {
          if (throwable instanceof NotFoundException notFound)
            LOGGER.trace(LOG_PREFIX + notFound.getMessage());
          else
            LOGGER.error(LOG_PREFIX + "Failed to find trusted party with name '" + name + "'.\n" + throwable.getMessage());
        })
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(new InternalApplicationException("Failed to find trusted party with name '" + name + "'.")));
  }

  @Override
  public Mono<TrustedParty> findDefault() {
    return client.findDefaultId()
        .single()
        .onErrorMap(
            NoSuchElementException.class,
            _ -> new NotFoundException("The default trusted party was not found."))
        .onErrorMap(
            IndexOutOfBoundsException.class,
            _ -> new ConflictException("More than one default trusted party was found."))
        .flatMap(client::findById)
        .switchIfEmpty(Mono.error(() -> new NotFoundException("The default trusted party was not found.")))
        .map(TrustedPartyFactory::build)
        .doOnSuccess(_ -> LOGGER.trace(LOG_PREFIX + "Found the default trusted party."))
        .doOnError(throwable -> {
          if (throwable instanceof NotFoundException notFound)
            LOGGER.trace(LOG_PREFIX + notFound.getMessage());
          else
            LOGGER.error(LOG_PREFIX + "Failed to find the default trusted party.\n" + throwable.getMessage());
        })
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(new InternalApplicationException("Failed to find the default trusted party.")));
  }

  @Override
  public Mono<TrustedParty> findByOrganizationIdentifier(String organizationIdentifier) {
    return client.findByOrganizationIdentifier(organizationIdentifier)
        .single()
        .onErrorMap(
            NoSuchElementException.class,
            _ -> new NotFoundException("Trusted party for organization with identifier '" + organizationIdentifier + "' was not found."))
        .onErrorMap(
            IndexOutOfBoundsException.class,
            _ -> new ConflictException("More than one trusted party was found for organization with identifier '" + organizationIdentifier + "'."))
        .map(TrustedPartyFactory::build)
        .doOnSuccess(_ -> LOGGER.trace(LOG_PREFIX + "Found trusted party for organization with identifier '" + organizationIdentifier + "'."))
        .doOnError(throwable -> {
          if (throwable instanceof NotFoundException notFound)
            LOGGER.trace(LOG_PREFIX + notFound.getMessage());
          else
            LOGGER.error(LOG_PREFIX + "Failed to find trusted party for organization with identifier '" + organizationIdentifier + "'.\n" + throwable.getMessage());
        })
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(
            new InternalApplicationException("Failed to find trusted party for organization with identifier '" + organizationIdentifier + "'.")));
  }

  @Override
  public Mono<String> findUrlByOrganizationIdentifier(String organizationIdentifier) {
    return client.findIdByOrganizationIdentifier(organizationIdentifier)
        .single()
        .onErrorMap(
            NoSuchElementException.class,
            _ -> new NotFoundException("Trusted party for organization with identifier '" + organizationIdentifier + "' was not found."))
        .onErrorMap(
            IndexOutOfBoundsException.class,
            _ -> new ConflictException("More than one trusted party was found for organization with identifier '" + organizationIdentifier + "'."))
        .flatMap(client::findUrlById)
        .switchIfEmpty(Mono.error(() -> new NotFoundException("Trusted party URL for organization with identifier '" + organizationIdentifier + "' was not found.")))
        .doOnSuccess(_ -> LOGGER.trace(LOG_PREFIX + "Found trusted party URL for organization with identifier '" + organizationIdentifier + "'."))
        .doOnError(throwable -> {
          if (throwable instanceof NotFoundException notFound)
            LOGGER.trace(LOG_PREFIX + notFound.getMessage());
          else
            LOGGER.error(LOG_PREFIX + "Failed to find trusted party URL for organization with identifier '" + organizationIdentifier + "'.\n" + throwable.getMessage());
        })
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(
            new InternalApplicationException("Failed to find trusted party URL for organization with identifier '" + organizationIdentifier + "'.")));
  }

}
