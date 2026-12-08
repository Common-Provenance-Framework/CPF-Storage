package org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.commonprovenance.framework.store.exceptions.ApplicationException;
import org.commonprovenance.framework.store.exceptions.ConflictException;
import org.commonprovenance.framework.store.exceptions.InternalApplicationException;
import org.commonprovenance.framework.store.exceptions.InvalidValueException;
import org.commonprovenance.framework.store.exceptions.NotFoundException;
import org.commonprovenance.framework.store.model.Document;
import org.commonprovenance.framework.store.model.Token;
import org.commonprovenance.framework.store.model.TrustedParty;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.TokenRepository;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.model.node.TokenNode;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.model.node.TrustedPartyNode;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.model.relation.WasIssuedBy;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j.client.TokenNeo4jRepositoryClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;

import io.vavr.control.Either;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import reactor.test.StepVerifierOptions;

@ExtendWith(MockitoExtension.class)
@DisplayName("TokenNeo4jRepository")
class TokenNeo4jRepositoryTest {
  private static final String DOCUMENT_IDENTIFIER = "a45e5ccb-c486-4f77-8655-b4de9a2bac00";
  private static final String TOKEN_ID = "4:c07ee6e7-57c3-477f-9201-b05fab4c0316:71";
  private static final String TOKEN_ID_2 = "4:c07ee6e7-57c3-477f-9201-b05fab4c0316:72";
  private static final String TOKEN_JWT = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjM0NTY3ODkwIiwibmFtZSI6IkpvaG4gRG9lIiwiYWRtaW4iOnRydWUsImlhdCI6MTUxNjIzOTAyMn0.KMUFsIDTnFmyG3nMiGM6H9FNFUROf3wh7SmqJp-QV30";
  private static final String TRUSTED_PARTY_ID = "TrustedParty";
  private static final String TRUSTED_PARTY_CERT = "tp_cert";
  private static final String TRUSTED_PARTY_URL = "http://localhost:8020/";

  @Mock
  private TokenNeo4jRepositoryClient client;

  @Mock
  private Token token;

  @Mock
  private TrustedParty trustedParty;

  @Mock
  private Document document;

  private TokenRepository repository;

  @BeforeEach
  void setUp() {
    repository = new TokenNeo4jRepository(client);
  }

  @Nested
  @DisplayName("save")
  class Save {
    @BeforeEach
    void setUp() {
      when(token.getJwt()).thenReturn(TOKEN_JWT);
    }

    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @Test
      @DisplayName("saves a token node and completes")
      void save_savesTokenNodeAndCompletes() {
        when(client.save(any(TokenNode.class)))
            .thenAnswer(invocation -> {
              TokenNode node = invocation.getArgument(0);
              return Mono.just(node);
            });

        StepVerifier.create(
            repository.save(token),
            StepVerifierOptions.create().scenarioName("should save the token node"))
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {
      @Test
      @DisplayName("maps an optimistic locking failure to an internal application exception")
      void save_mapsOptimisticLockingFailureToInternalApplicationException() {
        final String MESSAGE = "Save failed.";
        when(client.save(any(TokenNode.class)))
            .thenReturn(Mono.error(() -> new OptimisticLockingFailureException(MESSAGE)));

        StepVerifier.create(
            repository.save(token),
            StepVerifierOptions.create().scenarioName("should map the persistence failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Failed to save token to the database.",
                  exception.getMessage(),
                  "should have the exact error message");

              Throwable cause = exception.getCause();
              assertNotNull(cause, "should have a cause");
              assertInstanceOf(OptimisticLockingFailureException.class, cause, "should preserve the persistence exception");
              assertEquals(MESSAGE, cause.getMessage(), "should have the exact cause message");
            });
      }
    }
  }

  @Nested
  @DisplayName("getTokenByDocumentIdentifier")
  class GetTokenByDocumentIdentifier {
    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @Test
      @DisplayName("finds the token by document identifier and builds it with its trusted party")
      void getTokenByDocumentIdentifier_buildsTokenWithTrustedParty() {
        TrustedPartyNode tpNode = new TrustedPartyNode(TRUSTED_PARTY_ID, TRUSTED_PARTY_CERT, TRUSTED_PARTY_URL, true, true, true);
        WasIssuedBy wibRelation = new WasIssuedBy(tpNode);
        TokenNode tokenNode = new TokenNode(TOKEN_ID, TOKEN_JWT, List.of(wibRelation));

        when(client.findTokenIdsByDocumentIdentifier(DOCUMENT_IDENTIFIER))
            .thenReturn(Flux.just(TOKEN_ID));
        when(client.findById(TOKEN_ID)).thenReturn(Mono.just(tokenNode));

        StepVerifier.create(
            repository.getTokenByDocumentIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should emit the token with its trusted party"))
            .assertNext((Token actual) -> {
              assertEquals(TOKEN_JWT, actual.getJwt(), "should preserve the JWT from the token node");
              assertEquals(1516239022L, actual.getCreatedOn(), "should preserve the creation timestamp from the token node");
              assertTrue(actual.getTrustedParty().isPresent(), "should include the trusted party from the token node");
              TrustedParty trustedParty = actual.getTrustedParty().get();
              assertEquals(TRUSTED_PARTY_ID, trustedParty.getId(), "should preserve the trusted party ID");
              assertEquals(Optional.of(TRUSTED_PARTY_URL), trustedParty.getUrl(), "should preserve the trusted party URL");
              assertEquals(TRUSTED_PARTY_CERT, trustedParty.getClientCertificate(), "should preserve the trusted party client certificate");
            })
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {

      @Test
      @DisplayName("signals not found when the token node does not exist")
      void getTokenByDocumentIdentifier_signalsNotFoundWhenTokenNodeDoesNotExist() {
        when(client.findTokenIdsByDocumentIdentifier(DOCUMENT_IDENTIFIER)).thenReturn(Flux.just(TOKEN_ID));
        when(client.findById(TOKEN_ID)).thenReturn(Mono.empty());

        StepVerifier.create(repository.getTokenByDocumentIdentifier(DOCUMENT_IDENTIFIER))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should signal an application exception");
              assertInstanceOf(NotFoundException.class, exception, "should signal that the token was not found");
              assertEquals(
                  "Token for document with identifier '" + DOCUMENT_IDENTIFIER + "' was not found.",
                  exception.getMessage(),
                  "should identify the document whose token was not found");

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");

            });
      }

      @Test
      @DisplayName("maps a token ID lookup failure to an internal application exception")
      void getTokenByDocumentIdentifier_mapsTokenIdLookupFailureToInternalApplicationException() {
        final String MESSAGE = "Token ID lookup failed.";
        when(client.findTokenIdsByDocumentIdentifier(DOCUMENT_IDENTIFIER))
            .thenReturn(Flux.error(() -> new OptimisticLockingFailureException(MESSAGE)));

        StepVerifier.create(
            repository.getTokenByDocumentIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should map the token ID lookup failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Failed to find token ID for document with identifier '" + DOCUMENT_IDENTIFIER + "'.",
                  exception.getMessage(),
                  "should have the exact error message");

              Throwable cause = exception.getCause();
              assertNotNull(cause, "should have a cause");
              assertInstanceOf(OptimisticLockingFailureException.class, cause, "should preserve the persistence exception");
              assertEquals(MESSAGE, cause.getMessage(), "should have the exact cause message");
            });
      }
    }
  }

  @Nested
  @DisplayName("getTokenIdByDocumentIdentifier")
  class GetTokenIdByDocumentIdentifier {
    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @Test
      @DisplayName("finds the token ID for the document")
      void getTokenIdByDocumentIdentifier_emitsTokenId() {
        when(client.findTokenIdsByDocumentIdentifier(DOCUMENT_IDENTIFIER)).thenReturn(Flux.just(TOKEN_ID));

        StepVerifier.create(
            repository.getTokenIdByDocumentIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should emit the token ID"))
            .expectNext(TOKEN_ID)
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {
      @Test
      @DisplayName("signals not found when no token ID exists for the document")
      void getTokenIdByDocumentIdentifier_signalsNotFoundWhenNoTokenIdExists() {
        when(client.findTokenIdsByDocumentIdentifier(DOCUMENT_IDENTIFIER)).thenReturn(Flux.empty());

        StepVerifier.create(repository.getTokenIdByDocumentIdentifier(DOCUMENT_IDENTIFIER))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should signal an application exception");
              assertInstanceOf(NotFoundException.class, exception, "should signal that the token ID was not found");
              assertEquals(
                  "Token ID for document with identifier '" + DOCUMENT_IDENTIFIER + "' was not found.",
                  exception.getMessage(),
                  "should identify the document whose token ID was not found");

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });

      }

      @Test
      @DisplayName("signals a conflict when multiple token IDs exist for the document")
      void getTokenIdByDocumentIdentifier_signalsConflictWhenMultipleTokenIdsExist() {
        when(client.findTokenIdsByDocumentIdentifier(DOCUMENT_IDENTIFIER))
            .thenReturn(Flux.just(TOKEN_ID, TOKEN_ID_2));

        StepVerifier.create(repository.getTokenIdByDocumentIdentifier(DOCUMENT_IDENTIFIER))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should signal an application exception");
              assertInstanceOf(ConflictException.class, exception, "should signal conflicting token IDs");
              assertEquals(
                  "More than one token ID was found for document with identifier '" + DOCUMENT_IDENTIFIER + "'.",
                  exception.getMessage(),
                  "should identify the document with multiple token IDs");

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("maps a token ID lookup failure to an internal application exception")
      void getTokenIdByDocumentIdentifier_mapsTokenIdLookupFailureToInternalApplicationException() {
        final String MESSAGE = "Token ID lookup failed.";
        when(client.findTokenIdsByDocumentIdentifier(DOCUMENT_IDENTIFIER))
            .thenReturn(Flux.error(() -> new OptimisticLockingFailureException(MESSAGE)));

        StepVerifier.create(
            repository.getTokenIdByDocumentIdentifier(DOCUMENT_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should map the token ID lookup failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Failed to find token ID for document with identifier '" + DOCUMENT_IDENTIFIER + "'.",
                  exception.getMessage(),
                  "should have the exact error message");

              Throwable cause = exception.getCause();
              assertNotNull(cause, "should have a cause");
              assertInstanceOf(OptimisticLockingFailureException.class, cause, "should preserve the persistence exception");
              assertEquals(MESSAGE, cause.getMessage(), "should have the exact cause message");
            });
      }
    }
  }

  @Nested
  @DisplayName("connectWasIssuedBy")
  class ConnectWasIssuedBy {
    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @Test
      @DisplayName("creates a WasIssuedBy relationship from the token to the trusted party")
      void connectWasIssuedBy_createsRelationshipAndCompletes() {
        when(document.getIdentifier()).thenReturn(Either.right(DOCUMENT_IDENTIFIER));
        when(trustedParty.getId()).thenReturn(TRUSTED_PARTY_ID);
        when(client.findTokenIdsByDocumentIdentifier(DOCUMENT_IDENTIFIER)).thenReturn(Flux.just(TOKEN_ID));
        when(client.createWasIssuedByRelationship(TOKEN_ID, TRUSTED_PARTY_ID)).thenReturn(Mono.just(true));

        StepVerifier.create(
            repository.connectWasIssuedBy(Optional.of(trustedParty)).apply(document),
            StepVerifierOptions.create().scenarioName("should create the issued-by relationship"))
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {

      @Test
      @DisplayName("propagates an error when the document identifier is invalid")
      void connectWasIssuedBy_propagatesDocumentIdentifierError() {
        final String MESSAGE = "Document identifier cannot be null.";
        when(document.getIdentifier()).thenReturn(Either.left(new InternalApplicationException(MESSAGE)));

        StepVerifier.create(repository.connectWasIssuedBy(Optional.of(trustedParty)).apply(document))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should signal an application exception");
              assertInstanceOf(InternalApplicationException.class, exception, "should propagate the document identifier error");
              assertEquals(MESSAGE, exception.getMessage(), "should preserve the document identifier error message");

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("signals an invalid value when no trusted party is specified")
      void connectWasIssuedBy_signalsInvalidValueWhenTrustedPartyIsMissing() {
        when(document.getIdentifier()).thenReturn(Either.right(DOCUMENT_IDENTIFIER));
        when(client.findTokenIdsByDocumentIdentifier(DOCUMENT_IDENTIFIER)).thenReturn(Flux.just(TOKEN_ID));

        StepVerifier.create(repository.connectWasIssuedBy(Optional.empty()).apply(document))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should signal an application exception");
              assertInstanceOf(InvalidValueException.class, exception, "should signal that the trusted party is missing");
              assertEquals("Trusted party was not specified.", exception.getMessage(), "should describe the missing trusted party");

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("maps a relationship creation failure to an internal application exception")
      void connectWasIssuedBy_mapsRelationshipFailureToInternalApplicationException() {
        final String MESSAGE = "Relationship creation failed";
        when(document.getIdentifier()).thenReturn(Either.right(DOCUMENT_IDENTIFIER));
        when(trustedParty.getId()).thenReturn(TRUSTED_PARTY_ID);
        when(client.findTokenIdsByDocumentIdentifier(DOCUMENT_IDENTIFIER)).thenReturn(Flux.just(TOKEN_ID));
        when(client.createWasIssuedByRelationship(TOKEN_ID, TRUSTED_PARTY_ID))
            .thenReturn(Mono.error(() -> new IllegalStateException(MESSAGE)));

        StepVerifier.create(repository.connectWasIssuedBy(Optional.of(trustedParty)).apply(document))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should signal an application exception");
              assertInstanceOf(InternalApplicationException.class, exception, "should signal a relationship creation failure");
              assertEquals("Failed to connect token to trusted party.", exception.getMessage(), "should describe the relationship creation failure");

              Throwable cause = exception.getCause();
              assertNotNull(cause, "should have a cause");
              assertInstanceOf(IllegalStateException.class, cause, "should preserve the relationship failure");
              assertEquals(MESSAGE, cause.getMessage(), "should preserve the relationship failure message");
            });
      }
    }
  }
}
