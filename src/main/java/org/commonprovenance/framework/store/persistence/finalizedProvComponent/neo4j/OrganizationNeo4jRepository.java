package org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j;

import static org.commonprovenance.framework.store.common.composition.Reactor.MONO;

import java.util.NoSuchElementException;
import java.util.function.Function;

import org.commonprovenance.framework.store.exceptions.ConflictException;
import org.commonprovenance.framework.store.exceptions.InternalApplicationException;
import org.commonprovenance.framework.store.exceptions.NotFoundException;
import org.commonprovenance.framework.store.exceptions.factory.ApplicationExceptionFactory;
import org.commonprovenance.framework.store.model.Document;
import org.commonprovenance.framework.store.model.Organization;
import org.commonprovenance.framework.store.model.TrustedParty;
import org.commonprovenance.framework.store.model.factory.OrganizationFactory;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.OrganizationRepository;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.model.factory.OrganizationNodeFactory;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j.client.OrganizationNeo4jRepositoryClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import reactor.core.publisher.Mono;

@Repository
public class OrganizationNeo4jRepository implements OrganizationRepository {
  private final String LOG_PREFIX = "OrganizationNeo4jRepository: ";
  private static final Logger LOGGER = LoggerFactory.getLogger(OrganizationNeo4jRepository.class);

  private final OrganizationNeo4jRepositoryClient client;

  public OrganizationNeo4jRepository(OrganizationNeo4jRepositoryClient client) {
    this.client = client;
  }

  @Override
  public Mono<Void> save(Organization organization) {
    return Mono.just(organization)
        .map(OrganizationNodeFactory::build)
        .flatMap(client::save)
        .then()
        .doOnSuccess(_ -> LOGGER.trace(LOG_PREFIX + "Organization has been saved to the database."))
        .doOnError(throwable -> LOGGER.error(LOG_PREFIX + "Organization could not be saved to the database.\n" + throwable.getMessage()))
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(new InternalApplicationException("Organization could not be saved to the database.")));
  }

  @Override
  public Mono<Void> update(Organization organization) {
    return client.updateCertificates(
        organization.getIdentifier(),
        organization.getClientCertificate(),
        organization.getIntermediateCertificates())
        .then()
        .doOnSuccess(_ -> LOGGER.trace(LOG_PREFIX + "Organization has been updated in the database."))
        .doOnError(throwable -> LOGGER.error(LOG_PREFIX + "Organization could not be updated in the database.\n" + throwable.getMessage()))
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(new InternalApplicationException("Organization could not be updated in the database.")));
  }

  @Override
  public Mono<Void> connectTrusts(Organization organization) {
    return MONO.combineM(
        Mono.just(organization)
            .map(Organization::getIdentifier),
        Mono.just(organization)
            .flatMap(MONO.liftOptionalToMono(Organization::getTrustedParty))
            .switchIfEmpty(Mono.error(() -> new InternalApplicationException("Trusted party has not been loaded into the organization yet.")))
            .map(TrustedParty::getId),
        client::createTrustsRelationship)
        .then()
        .doOnSuccess(_ -> LOGGER.trace(
            LOG_PREFIX + "Organization with identifier '" + organization.getIdentifier() + "' has been connected to trusted party with name '"
                + organization.getTrustedParty().map(TrustedParty::getId).orElse("unknown") + "'."))
        .doOnError(throwable -> LOGGER.error(
            LOG_PREFIX + "Organization with identifier '" + organization.getIdentifier() + "' could not be connected to trusted party with name '"
                + organization.getTrustedParty().map(TrustedParty::getId).orElse("unknown") + "'.\n" + throwable.getMessage()))
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(
            new InternalApplicationException("Organization could not be connected to trusted party.")));
  }

  @Override
  public Mono<Organization> findByIdentifier(String identifier) {
    return Mono.just(identifier)
        .flatMapMany(client::getByIdentifier)
        .single()
        .onErrorMap(
            NoSuchElementException.class,
            _ -> new NotFoundException("Organization with identifier '" + identifier + "' was not found."))
        .onErrorMap(
            IndexOutOfBoundsException.class,
            _ -> new ConflictException("More than one organization has identifier '" + identifier + "'."))
        .map(OrganizationFactory::build)
        .doOnSuccess(_ -> LOGGER.trace(LOG_PREFIX + "Organization with identifier '" + identifier + "' has been found."))
        .doOnError(throwable -> {
          if (throwable instanceof NotFoundException notFound)
            LOGGER.trace(LOG_PREFIX + notFound.getMessage());
          else
            LOGGER.error(LOG_PREFIX + "Search for organization with identifier '" + identifier + "' failed.\n" + throwable.getMessage());
        })
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(new InternalApplicationException("Search for organization with identifier '" + identifier + "' failed.")));

  }

  @Override
  public Mono<Boolean> existsByIdentifier(String identifier) {
    return Mono.just(identifier)
        .flatMap(client::countByIdentifier)
        .flatMap(MONO.<Integer> makeSure(
            occurrence -> occurrence == 0 || occurrence == 1,
            occurrence -> new ConflictException("More than one organization has identifier '" + identifier + "'.")))
        .map(occurrence -> occurrence == 1)
        .doOnSuccess(exists -> {
          if (exists)
            LOGGER.trace(LOG_PREFIX + "Organization with identifier '" + identifier + "' exists.");
          else
            LOGGER.trace(LOG_PREFIX + "Organization with identifier '" + identifier + "' does not exist.");
        })
        .doOnError(throwable -> LOGGER.error(LOG_PREFIX + "Organization existence validation for identifier '" + identifier + "' failed.\n" + throwable.getMessage()))
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(
            new InternalApplicationException("Organization existence validation for identifier '" + identifier + "' failed.")));
  }

  @Override
  public Function<Document, Mono<Void>> connectOwns(String identifier) {
    return (Document document) -> MONO.combineM(
        MONO.<String> makeSureNotNullWithMessage("Organization identifier cannot be null.")
            .apply(identifier),
        Mono.justOrEmpty(document)
            .flatMap(MONO.liftEffectToMono(Document::getIdentifier, new InternalApplicationException("Document identifier cannot be null."))),
        client::createOwnsRelationship)
        .then()
        .doOnSuccess(_ -> LOGGER.trace(
            LOG_PREFIX + "Organization with identifier '" + identifier
                + "' has been connected to document with identifier '"
                + document.getIdentifier().get() + "'."))
        .doOnError(throwable -> LOGGER.error(
            LOG_PREFIX + "Organization with identifier '" + identifier
                + "' could not be connected to document with identifier '"
                + document.getIdentifier().getOrElse("unknown") + "'.\n"
                + throwable.getMessage()))
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(
            new InternalApplicationException("Organization could not be connected to document.")));
  }

}
