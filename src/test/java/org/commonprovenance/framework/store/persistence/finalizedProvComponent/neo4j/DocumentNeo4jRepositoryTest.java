package org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.text.ParseException;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Optional;

import org.commonprovenance.framework.store.exceptions.ApplicationException;
import org.commonprovenance.framework.store.exceptions.ConflictException;
import org.commonprovenance.framework.store.exceptions.InternalApplicationException;
import org.commonprovenance.framework.store.exceptions.NotFoundException;
import org.commonprovenance.framework.store.model.Document;
import org.commonprovenance.framework.store.model.GraphFormat;
import org.commonprovenance.framework.store.model.Token;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.DocumentRepository;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.model.node.DocumentNode;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.model.node.TokenNode;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j.client.DocumentNeo4jRepositoryClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import io.vavr.control.Either;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import reactor.test.StepVerifierOptions;

@ExtendWith(MockitoExtension.class)
@DisplayName("DocumentNeo4jRepository")
class DocumentNeo4jRepositoryTest {
  private final String DOCUMENT_IDENTIFIER = "a45e5ccb-c486-4f77-8655-b4de9a2bac00";
  private final String ORGANIZATION_IDENTIFIER_1 = "a45e5ccb-c486-4f77-8655-b4de9a2bac11";
  private final String ORGANIZATION_IDENTIFIER_2 = "a45e5ccb-c486-4f77-8655-b4de9a2bac22";
  private final String DOCUMENT_GRPH = "base64_graph";
  private final GraphFormat DOCUMENT_GRPH_FORMAT = GraphFormat.JSON;
  private final String TOKEN_JWT = "jwt_token";
  private final String DOCUMENT_ID_1 = "4:c07ee6e7-57c3-477f-9201-b05fab4c0316:1";
  private final String DOCUMENT_ID_2 = "4:c07ee6e7-57c3-477f-9201-b05fab4c0316:2";

  @Mock
  private DocumentNeo4jRepositoryClient client;

  @Mock
  private Document document;

  @Mock
  private Token token;

  @Mock
  private DocumentNode documentNode;

  @Mock
  private TokenNode tokenNode;

  @Mock
  private SignedJWT signedJWT;

  @Mock
  private JWTClaimsSet jwtClaimsSet;

  private DocumentRepository repository;

  @BeforeEach
  void setUp() {
    repository = new DocumentNeo4jRepository(client);
  }

  @Nested
  @DisplayName("save")
  class Save {
    @BeforeEach
    void setUp() {
      when(document.getIdentifier()).thenReturn(Either.right(DOCUMENT_IDENTIFIER));
      when(document.getGraph()).thenReturn(DOCUMENT_GRPH);
      when(document.getFormat()).thenReturn(DOCUMENT_GRPH_FORMAT);
      when(document.getToken()).thenReturn(Optional.of(token));

      when(token.getJwt()).thenReturn(TOKEN_JWT);
    }

    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @Test
      @DisplayName("saves a new document node and completes")
      void save_savesDocumentNodeAndCompletes() {
        when(client.save(any(DocumentNode.class)))
            .thenAnswer(invocation -> {
              DocumentNode node = invocation.getArgument(0);
              return Mono.just(node);
            });

        StepVerifier.create(
            repository.save(document),
            StepVerifierOptions.create().scenarioName("should save the document node"))
            .verifyComplete();
      }

    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {
      @Test
      @DisplayName("maps an optimistic locking failure to an internal application exception")
      void save_mapsOptimisticLockingFailureToInternalApplicationException() {
        final String MESSAGE = "Entity is assumed to be present but does not exist in the database.";
        when(client.save(any(DocumentNode.class)))
            .thenAnswer(_ -> Mono.error(() -> new OptimisticLockingFailureException(MESSAGE)));

        StepVerifier.create(
            repository.save(document),
            StepVerifierOptions.create().scenarioName("should map the persistence failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Document has not been saved into DB!",
                  exception.getMessage(),
                  "should have exact error message");

              Throwable cause = exception.getCause();
              assertNotNull(cause, "should have a cause");
              assertInstanceOf(OptimisticLockingFailureException.class, cause, "should preserve the OptimisticLockingFailureException");
              assertEquals(
                  MESSAGE,
                  cause.getMessage(),
                  "should have exact error message");
            });
      }
    }
  }

  @Nested
  @DisplayName("findByIdentifier")
  class FindByIdentifier {

    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @Test
      @DisplayName("finds and emits a hydrated document")
      void findByIdentifier_emitsHydratedDocument() throws ParseException {
        try (MockedStatic<SignedJWT> signedJWTCls = mockStatic(SignedJWT.class)) {

          when(client.getIdByIdentifier(DOCUMENT_IDENTIFIER))
              .thenAnswer(_ -> Flux.just(DOCUMENT_ID_1));

          when(client.findById(DOCUMENT_ID_1))
              .thenAnswer(_ -> Mono.just(documentNode));

          when(documentNode.graph()).thenReturn(DOCUMENT_GRPH);
          when(documentNode.format()).thenReturn(GraphFormat.JSON.toString());
          when(documentNode.tokens()).thenReturn(List.of(tokenNode));

          when(tokenNode.jwt()).thenReturn(TOKEN_JWT);

          signedJWTCls.when(() -> SignedJWT.parse(TOKEN_JWT))
              .thenReturn(signedJWT);

          when(signedJWT.getJWTClaimsSet()).thenReturn(jwtClaimsSet);

          when(jwtClaimsSet.getIssueTime()).thenReturn(new GregorianCalendar(2026, 12, 1, 12, 0, 0).getTime());

          StepVerifier.create(
              repository.findByIdentifier(DOCUMENT_IDENTIFIER),
              StepVerifierOptions.create().scenarioName("should emit a fully hydrated document"))
              .assertNext(document -> {
                assertInstanceOf(Document.class, document, "should emit a Document");
                assertEquals(DOCUMENT_GRPH, document.getGraph(), "should have exact graph");
                assertEquals(GraphFormat.JSON, document.getFormat(), "should have JSON format");
                assertTrue(document.getToken().isPresent(), "should have token");
                assertInstanceOf(Token.class, document.getToken().get(), "should have a Token");

                Token actualToken = document.getToken().get();
                assertEquals(TOKEN_JWT, actualToken.getJwt(), "should have exact JWT");
                assertEquals(1798804800L, actualToken.getCreatedOn(), "should have exact creation time");

                assertFalse(actualToken.getTrustedParty().isPresent(), "should not include a trusted party");

              })
              .verifyComplete();
        }

      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {
      @Test
      @DisplayName("throws not found when no document ID exists for the identifier")
      void findByIdentifier_throwsNotFoundWhenNoDocumentIdExists() {
        when(client.getIdByIdentifier(DOCUMENT_IDENTIFIER))
            .thenAnswer(_ -> Flux.empty());

        StepVerifier.create(
            repository.findByIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should fail because no document ID exists"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(NotFoundException.class, exception, "should be a NotFoundException");
              assertEquals(
                  "Document with identifier '" + DOCUMENT_IDENTIFIER + "' has not been found!",
                  exception.getMessage(),
                  "should have exact error message");

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("throws conflict when multiple document IDs exist for the identifier")
      void findByIdentifier_throwsConflictWhenMultipleDocumentIdsExist() {
        when(client.getIdByIdentifier(DOCUMENT_IDENTIFIER))
            .thenAnswer(_ -> Flux.just(DOCUMENT_ID_1, DOCUMENT_ID_2));

        StepVerifier.create(
            repository.findByIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should fail because multiple document IDs exist"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(ConflictException.class, exception, "should be a ConflictException");
              assertEquals(
                  "There is more then one document with identifier '" + DOCUMENT_IDENTIFIER + "'!",
                  exception.getMessage(),
                  "should have exact error message");

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("throws not found when no document node exists for the ID")
      void findByIdentifier_throwsNotFoundWhenNoDocumentNodeExists() {
        when(client.getIdByIdentifier(DOCUMENT_IDENTIFIER))
            .thenAnswer(_ -> Flux.just(DOCUMENT_ID_1));

        when(client.findById(DOCUMENT_ID_1))
            .thenAnswer(_ -> Mono.empty());

        StepVerifier.create(
            repository.findByIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should fail because no document node exists"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(NotFoundException.class, exception, "should be a NotFoundException");
              assertEquals(
                  "Document with identifier '" + DOCUMENT_IDENTIFIER + "' has not been found!",
                  exception.getMessage(),
                  "should have exact error message");

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("maps a document lookup failure to an internal application exception")
      void findByIdentifier_mapsLookupFailureToInternalApplicationException() {
        final String MESSAGE = "Id is null";
        when(client.getIdByIdentifier(DOCUMENT_IDENTIFIER))
            .thenAnswer(_ -> Flux.just(DOCUMENT_ID_1));

        when(client.findById(DOCUMENT_ID_1))
            .thenAnswer(_ -> Mono.error(() -> new IllegalArgumentException(MESSAGE)));

        StepVerifier.create(
            repository.findByIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should map the document lookup failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Search Document with identifier '" + DOCUMENT_IDENTIFIER + "' has been failed!",
                  exception.getMessage(),
                  "should have exact error message");

              Throwable cause = exception.getCause();
              assertNotNull(cause, "should have a cause");
              assertInstanceOf(IllegalArgumentException.class, cause, "should preserve the IllegalArgumentException");
              assertEquals(
                  MESSAGE,
                  cause.getMessage(),
                  "should have exact error message");
            });
      }
    }
  }

  @Nested
  @DisplayName("existsByIdentifier")
  class ExistsByIdentifier {
    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @Test
      @DisplayName("emits true when exactly one document exists")
      void existsByIdentifier_emitsTrueWhenDocumentExists() {
        when(client.countByIdentifier(DOCUMENT_IDENTIFIER))
            .thenAnswer(_ -> Mono.just(1));

        StepVerifier.create(
            repository.existsByIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should emit true"))
            .assertNext(exists -> {
              assertTrue(exists, "should emit true");
            })
            .verifyComplete();

      }

      @Test
      @DisplayName("emits false when no document exists")
      void existsByIdentifier_emitsFalseWhenDocumentDoesNotExist() {
        when(client.countByIdentifier(DOCUMENT_IDENTIFIER))
            .thenAnswer(_ -> Mono.just(0));

        StepVerifier.create(
            repository.existsByIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should emit false"))
            .assertNext(exists -> {
              assertFalse(exists, "should emit false");
            })
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {
      @Test
      @DisplayName("throws conflict when multiple documents exist for the identifier")
      void existsByIdentifier_throwsConflictWhenMultipleDocumentsExist() {
        when(client.countByIdentifier(DOCUMENT_IDENTIFIER))
            .thenAnswer(_ -> Mono.just(3));

        StepVerifier.create(
            repository.existsByIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should reject multiple matching documents"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(ConflictException.class, exception, "should be a ConflictException");
              assertEquals(
                  "There is more then one document with identifier '" + DOCUMENT_IDENTIFIER + "'!",
                  exception.getMessage(),
                  "should have exact error message");

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("maps an existence check failure to an internal application exception")
      void existsByIdentifier_mapsFailureToInternalApplicationException() {
        final String MESSAGE = "Id is null";

        when(client.countByIdentifier(DOCUMENT_IDENTIFIER))
            .thenAnswer(_ -> Mono.error(() -> new IllegalArgumentException(MESSAGE)));

        StepVerifier.create(
            repository.existsByIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should map the existence check failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Document existence validation with identifier '" + DOCUMENT_IDENTIFIER + "' has been failed!",
                  exception.getMessage(),
                  "should have exact error message");

              Throwable cause = exception.getCause();
              assertNotNull(cause, "should have a cause");
              assertInstanceOf(IllegalArgumentException.class, cause, "should preserve the IllegalArgumentException");
              assertEquals(
                  MESSAGE,
                  cause.getMessage(),
                  "should have exact error message");
            });
      }
    }
  }

  @Nested
  @DisplayName("getOrganizationIdentifierByIdentifier")
  class GetOrganizationIdentifierByIdentifier {
    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @Test
      @DisplayName("emits the organization identifier associated with the document")
      void getOrganizationIdentifierByIdentifier_emitsOrganizationIdentifier() {
        when(client.findOrganizationIdentifierByIdentifier(DOCUMENT_IDENTIFIER))
            .thenAnswer(_ -> Flux.just(ORGANIZATION_IDENTIFIER_1));

        StepVerifier.create(
            repository.getOrganizationIdentifierByIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should emit the associated organization identifier"))
            .assertNext(organizationIdentifier -> {
              assertEquals(ORGANIZATION_IDENTIFIER_1, organizationIdentifier, "should emit the exact organization identifier");
            })
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {
      @Test
      @DisplayName("throws not found when the document has no associated organization")
      void getOrganizationIdentifierByIdentifier_throwsNotFoundWhenNoOrganizationExists() {
        when(client.findOrganizationIdentifierByIdentifier(DOCUMENT_IDENTIFIER))
            .thenAnswer(_ -> Flux.empty());

        StepVerifier.create(
            repository.getOrganizationIdentifierByIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should fail because no organization is associated"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(NotFoundException.class, exception, "should be a NotFoundException");
              assertEquals(
                  "Document with identifier '" + DOCUMENT_IDENTIFIER + "' has not been found, or is not associated with any Organization!",
                  exception.getMessage(),
                  "should have exact error message");

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("throws conflict when multiple organizations are associated with the document")
      void getOrganizationIdentifierByIdentifier_throwsConflictWhenMultipleOrganizationsExist() {
        when(client.findOrganizationIdentifierByIdentifier(DOCUMENT_IDENTIFIER))
            .thenAnswer(_ -> Flux.just(ORGANIZATION_IDENTIFIER_1, ORGANIZATION_IDENTIFIER_2));

        StepVerifier.create(
            repository.getOrganizationIdentifierByIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should fail because multiple organizations are associated"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(ConflictException.class, exception, "should be a ConflictException");
              assertEquals(
                  "There is more then one Organizations associated with Document identifier '" + DOCUMENT_IDENTIFIER + "'!",
                  exception.getMessage(),
                  "should have exact error message");

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("maps an organization lookup failure to an internal application exception")
      void getOrganizationIdentifierByIdentifier_mapsLookupFailureToInternalApplicationException() {
        final String MESSAGE = "Identifier is null";
        when(client.findOrganizationIdentifierByIdentifier(DOCUMENT_IDENTIFIER))
            .thenAnswer(_ -> Flux.error(() -> new IllegalArgumentException(MESSAGE)));

        StepVerifier.create(
            repository.getOrganizationIdentifierByIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should map the organization lookup failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Organization identifier for Document with identifier '" + DOCUMENT_IDENTIFIER + "' has not been found!",
                  exception.getMessage(),
                  "should have exact error message");

              Throwable cause = exception.getCause();
              assertNotNull(cause, "should have a cause");
              assertInstanceOf(IllegalArgumentException.class, cause, "should preserve the IllegalArgumentException");
              assertEquals(
                  MESSAGE,
                  cause.getMessage(),
                  "should have exact error message");
            });
      }
    }

  }
}
