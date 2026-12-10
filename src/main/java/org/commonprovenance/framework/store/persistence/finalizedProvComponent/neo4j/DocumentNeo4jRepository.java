package org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j;

import static org.commonprovenance.framework.store.common.composition.Reactor.MONO;

import java.util.NoSuchElementException;

import org.commonprovenance.framework.store.exceptions.ConflictException;
import org.commonprovenance.framework.store.exceptions.InternalApplicationException;
import org.commonprovenance.framework.store.exceptions.NotFoundException;
import org.commonprovenance.framework.store.exceptions.factory.ApplicationExceptionFactory;
import org.commonprovenance.framework.store.model.Document;
import org.commonprovenance.framework.store.model.factory.DocumentFactory;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.DocumentRepository;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.model.factory.DocumentNodeFactory;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j.client.DocumentNeo4jRepositoryClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import reactor.core.publisher.Mono;

@Repository
public class DocumentNeo4jRepository implements DocumentRepository {
  private final String LOG_PREFIX = "DocumentNeo4jRepository: ";
  private static final Logger LOGGER = LoggerFactory.getLogger(DocumentNeo4jRepository.class);

  private final DocumentNeo4jRepositoryClient client;

  public DocumentNeo4jRepository(
      DocumentNeo4jRepositoryClient client) {
    this.client = client;
  }

  @Override
  public Mono<Void> save(Document document) {
    return Mono.just(document)
        .map(DocumentNodeFactory::buildWithRelations)
        .flatMap(client::save)
        .then()
        .doOnSuccess(_ -> LOGGER.trace(LOG_PREFIX + "Document was saved to the database."))
        .doOnError(throwable -> LOGGER.error(LOG_PREFIX + "Failed to save document to the database.\n" + throwable.getMessage()))
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(new InternalApplicationException("Failed to save document to the database.")));
  }

  @Override
  public Mono<Document> findByIdentifier(String identifier) {
    return Mono.just(identifier)
        .flatMapMany(client::getIdByIdentifier)
        .single()
        .onErrorMap(
            NoSuchElementException.class,
            _ -> new NotFoundException("Document with identifier '" + identifier + "' was not found."))
        .onErrorMap(
            IndexOutOfBoundsException.class,
            _ -> new ConflictException("More than one document has identifier '" + identifier + "'."))
        .flatMap(client::findById)
        .switchIfEmpty(Mono.error(() -> new NotFoundException("Document with identifier '" + identifier + "' was not found.")))
        .flatMap(MONO.liftEffectToMono(DocumentFactory::buildWithRelations))
        .doOnSuccess(_ -> LOGGER.trace(LOG_PREFIX + "Found document with identifier '" + identifier + "'."))
        .doOnError(throwable -> {
          if (throwable instanceof NotFoundException notFound)
            LOGGER.trace(LOG_PREFIX + notFound.getMessage());
          else
            LOGGER.error(LOG_PREFIX + "Failed to find document with identifier '" + identifier + "'.\n" + throwable.getMessage());
        })
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(new InternalApplicationException("Failed to find document with identifier '" + identifier + "'.")));
  }

  @Override
  public Mono<Boolean> existsByIdentifier(String identifier) {
    return Mono.just(identifier)
        .flatMap(client::countByIdentifier)
        .flatMap(MONO.<Integer> makeSure(
            occurrence -> occurrence == 0 || occurrence == 1,
            occurrence -> new ConflictException("More than one document has identifier '" + identifier + "'.")))
        .map(occurrence -> occurrence == 1)
        .doOnSuccess(exists -> {
          if (exists)
            LOGGER.trace(LOG_PREFIX + "Document with identifier '" + identifier + "' exists.");
          else
            LOGGER.trace(LOG_PREFIX + "Document with identifier '" + identifier + "' does not exist.");
        })
        .doOnError(throwable -> LOGGER.error(LOG_PREFIX + "Document existence validation for identifier '" + identifier + "' failed.\n" + throwable.getMessage()))
        .onErrorMap(
            ApplicationExceptionFactory.handleThrowable(new InternalApplicationException("Document existence validation for identifier '" + identifier + "' failed.")));
  }

  @Override
  public Mono<String> getOrganizationIdentifierByIdentifier(String identifier) {
    return client.findOrganizationIdentifierByIdentifier(identifier)
        .single()
        .onErrorMap(
            NoSuchElementException.class,
            _ -> new NotFoundException(
                "Document with identifier '" + identifier + "' was not found or is not associated with an organization."))
        .onErrorMap(
            IndexOutOfBoundsException.class,
            _ -> new ConflictException(
                "More than one organization is associated with document identifier '" + identifier + "'."))
        .doOnSuccess(_ -> LOGGER.trace(LOG_PREFIX + "Found organization identifier for document with identifier '" + identifier + "'."))
        .doOnError(throwable -> {
          if (throwable instanceof NotFoundException notFound)
            LOGGER.trace(LOG_PREFIX + notFound.getMessage());
          else
            LOGGER.error(LOG_PREFIX + "Failed to find organization identifier for document with identifier '" + identifier + "'.\n" + throwable.getMessage());
        })
        .onErrorMap(ApplicationExceptionFactory.handleThrowable(
            new InternalApplicationException("Failed to find organization identifier for document with identifier '" + identifier + "'.")));

  }

}
