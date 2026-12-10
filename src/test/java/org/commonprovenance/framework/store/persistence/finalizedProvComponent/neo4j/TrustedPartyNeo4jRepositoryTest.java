package org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.commonprovenance.framework.store.exceptions.ApplicationException;
import org.commonprovenance.framework.store.exceptions.ConflictException;
import org.commonprovenance.framework.store.exceptions.InternalApplicationException;
import org.commonprovenance.framework.store.exceptions.NotFoundException;
import org.commonprovenance.framework.store.model.TrustedParty;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.TrustedPartyRepository;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.model.node.TrustedPartyNode;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j.client.TrustedPartyNeo4jRepositoryClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import reactor.test.StepVerifierOptions;

@ExtendWith(MockitoExtension.class)
@DisplayName("TrustedPartyNeo4jRepository")
class TrustedPartyNeo4jRepositoryTest {
  private static final String TRUSTED_PARTY_NAME = "TrustedParty";
  private static final String TRUSTED_PARTY_NAME_2 = "TrustedParty2";
  private static final String TRUSTED_PARTY_ID = "4:c07ee6e7-57c3-477f-9201-b05fab4c0316:71";
  private static final String TRUSTED_PARTY_ID_2 = "4:c07ee6e7-57c3-477f-9201-b05fab4c0316:72";
  private static final String TRUSTED_PARTY_CERTIFICATE = "client-certificate";
  private static final String TRUSTED_PARTY_URL = "http://localhost:8020/api/v1/";
  private static final String ORGANIZATION_IDENTIFIER = "a45e5ccb-c486-4f77-8655-b4de9a2bac00";

  @Mock
  private TrustedParty trustedParty;

  @Mock
  private TrustedPartyNeo4jRepositoryClient client;

  private TrustedPartyRepository repository;

  @BeforeEach
  void setUp() {
    repository = new TrustedPartyNeo4jRepository(client);
  }

  @Nested
  @DisplayName("save")
  class Save {
    void setUp() {
      when(trustedParty.getId()).thenReturn(TRUSTED_PARTY_NAME);
      when(trustedParty.getClientCertificate()).thenReturn(TRUSTED_PARTY_CERTIFICATE);
      when(trustedParty.getUrl()).thenReturn(Optional.of(TRUSTED_PARTY_URL));
      when(trustedParty.getIsChecked()).thenReturn(true);
      when(trustedParty.getIsValid()).thenReturn(true);
      when(trustedParty.getIsDefault()).thenReturn(false);
    }

    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @Test
      @DisplayName("saves a trusted party node and completes")
      void save_savesTrustedPartyNodeAndCompletes() {
        when(client.save(any(TrustedPartyNode.class)))
            .thenAnswer(invocation -> Mono.just(invocation.getArgument(0)));

        StepVerifier.create(
            repository.save(trustedParty),
            StepVerifierOptions.create().scenarioName("should save the trusted party node"))
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {
      @Test
      @DisplayName("maps a persistence failure to an internal application exception")
      void save_mapsPersistenceFailureToInternalApplicationException() {
        final String MESSAGE = "Save failed.";
        when(client.save(any(TrustedPartyNode.class)))
            .thenReturn(Mono.error(() -> new OptimisticLockingFailureException(MESSAGE)));

        TrustedParty trustedParty = new TrustedParty(
            TRUSTED_PARTY_NAME,
            TRUSTED_PARTY_CERTIFICATE,
            TRUSTED_PARTY_URL,
            true,
            true,
            false);

        StepVerifier.create(repository.save(trustedParty))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Failed to save trusted party to the database.",
                  exception.getMessage(),
                  "should have the exact error message");

              Throwable cause = exception.getCause();
              assertNotNull(cause, "should have a cause");
              assertInstanceOf(OptimisticLockingFailureException.class, cause, "should preserve the persistence failure");
              assertEquals(MESSAGE, cause.getMessage(), "should have the exact cause message");
            });
      }
    }
  }

  @Nested
  @DisplayName("findByName")
  class FindByName {
    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @Test
      @DisplayName("finds the trusted party by name")
      void findByName_emitsTrustedParty() {
        when(client.findIdByName(TRUSTED_PARTY_NAME)).thenReturn(Flux.just(TRUSTED_PARTY_ID));
        when(client.findById(TRUSTED_PARTY_ID)).thenReturn(Mono.just(trustedPartyNode()));

        StepVerifier.create(
            repository.findByName(TRUSTED_PARTY_NAME),
            StepVerifierOptions.create().scenarioName("should emit the trusted party"))
            .assertNext(TrustedPartyNeo4jRepositoryTest.this::assertTrustedParty)
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {
      @Test
      @DisplayName("signals not found when no trusted party ID exists for the name")
      void findByName_signalsNotFoundWhenIdDoesNotExist() {
        when(client.findIdByName(TRUSTED_PARTY_NAME)).thenReturn(Flux.empty());

        StepVerifier.create(repository.findByName(TRUSTED_PARTY_NAME))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception);
              assertInstanceOf(NotFoundException.class, exception);
              assertEquals(
                  "Trusted party with name '" + TRUSTED_PARTY_NAME + "' was not found.",
                  exception.getMessage());

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("signals a conflict when multiple trusted party IDs exist for the name")
      void findByName_signalsConflictWhenMultipleIdsExist() {
        when(client.findIdByName(TRUSTED_PARTY_NAME)).thenReturn(Flux.just(TRUSTED_PARTY_ID, TRUSTED_PARTY_ID_2));

        StepVerifier.create(repository.findByName(TRUSTED_PARTY_NAME))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception);
              assertInstanceOf(ConflictException.class, exception);
              assertEquals(
                  "More than one trusted party was found with name '" + TRUSTED_PARTY_NAME + "'.",
                  exception.getMessage());

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("signals not found when the trusted party node does not exist")
      void findByName_signalsNotFoundWhenNodeDoesNotExist() {
        when(client.findIdByName(TRUSTED_PARTY_NAME)).thenReturn(Flux.just(TRUSTED_PARTY_ID));
        when(client.findById(TRUSTED_PARTY_ID)).thenReturn(Mono.empty());

        StepVerifier.create(repository.findByName(TRUSTED_PARTY_NAME))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception);
              assertInstanceOf(NotFoundException.class, exception);
              assertEquals(
                  "Trusted party with name '" + TRUSTED_PARTY_NAME + "' was not found.",
                  exception.getMessage());

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("maps a trusted party ID lookup failure to an internal application exception")
      void findByName_mapsTrustedPartyIdLookupFailureToInternalApplicationException() {
        final String MESSAGE = "Trusted party ID lookup failed.";
        when(client.findIdByName(TRUSTED_PARTY_NAME))
            .thenReturn(Flux.error(() -> new OptimisticLockingFailureException(MESSAGE)));

        StepVerifier.create(
            repository.findByName(TRUSTED_PARTY_NAME),
            StepVerifierOptions.create().scenarioName("should map the trusted party ID lookup failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Failed to find trusted party with name '" + TRUSTED_PARTY_NAME + "'.",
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
  @DisplayName("findDefault")
  class FindDefault {
    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @Test
      @DisplayName("finds the default trusted party")
      void findDefault_emitsTrustedParty() {
        when(client.findDefaultId()).thenReturn(Flux.just(TRUSTED_PARTY_ID));
        when(client.findById(TRUSTED_PARTY_ID)).thenReturn(Mono.just(trustedPartyNode()));

        StepVerifier.create(
            repository.findDefault(),
            StepVerifierOptions.create().scenarioName("should emit the default trusted party"))
            .assertNext(TrustedPartyNeo4jRepositoryTest.this::assertTrustedParty)
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {
      @Test
      @DisplayName("signals not found when no default trusted party exists")
      void findDefault_signalsNotFoundWhenIdDoesNotExist() {
        when(client.findDefaultId()).thenReturn(Flux.empty());

        StepVerifier.create(repository.findDefault())
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception);
              assertInstanceOf(NotFoundException.class, exception);
              assertEquals("The default trusted party was not found.", exception.getMessage());

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("signals a conflict when multiple default trusted parties exist")
      void findDefault_signalsConflictWhenMultipleIdsExist() {
        when(client.findDefaultId()).thenReturn(Flux.just(TRUSTED_PARTY_ID, TRUSTED_PARTY_ID_2));

        StepVerifier.create(repository.findDefault())
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception);
              assertInstanceOf(ConflictException.class, exception);
              assertEquals("More than one default trusted party was found.", exception.getMessage());

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("signals not found when the default trusted party node does not exist")
      void findDefault_signalsNotFoundWhenNodeDoesNotExist() {
        when(client.findDefaultId()).thenReturn(Flux.just(TRUSTED_PARTY_ID));
        when(client.findById(TRUSTED_PARTY_ID)).thenReturn(Mono.empty());

        StepVerifier.create(repository.findDefault())
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception);
              assertInstanceOf(NotFoundException.class, exception);
              assertEquals("The default trusted party was not found.", exception.getMessage());

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("maps a default trusted party ID lookup failure to an internal application exception")
      void findDefault_mapsDefaultTrustedPartyIdLookupFailureToInternalApplicationException() {
        final String MESSAGE = "Default trusted party ID lookup failed.";
        when(client.findDefaultId())
            .thenReturn(Flux.error(() -> new OptimisticLockingFailureException(MESSAGE)));

        StepVerifier.create(
            repository.findDefault(),
            StepVerifierOptions.create().scenarioName("should map the default trusted party ID lookup failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Failed to find the default trusted party.",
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
  @DisplayName("findByOrganizationIdentifier")
  class FindByOrganizationIdentifier {
    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @Test
      @DisplayName("finds the trusted party associated with the organization")
      void findByOrganizationIdentifier_emitsTrustedParty() {
        when(client.findByOrganizationIdentifier(ORGANIZATION_IDENTIFIER))
            .thenReturn(Flux.just(trustedPartyNode()));

        StepVerifier.create(
            repository.findByOrganizationIdentifier(ORGANIZATION_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should emit the organization's trusted party"))
            .assertNext(TrustedPartyNeo4jRepositoryTest.this::assertTrustedParty)
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {
      @Test
      @DisplayName("signals not found when no trusted party is found for the organization identifier")
      void findByOrganizationIdentifier_signalsNotFoundWhenNoTrustedPartyExists() {
        when(client.findByOrganizationIdentifier(ORGANIZATION_IDENTIFIER)).thenReturn(Flux.empty());

        StepVerifier.create(repository.findByOrganizationIdentifier(ORGANIZATION_IDENTIFIER))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception);
              assertInstanceOf(NotFoundException.class, exception);
              assertEquals(
                  "Trusted party for organization with identifier '" + ORGANIZATION_IDENTIFIER + "' was not found.",
                  exception.getMessage());

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("signals a conflict when multiple trusted parties are associated with the organization")
      void findByOrganizationIdentifier_signalsConflictWhenMultipleTrustedPartiesExist() {
        when(client.findByOrganizationIdentifier(ORGANIZATION_IDENTIFIER))
            .thenReturn(Flux.just(trustedPartyNode(), trustedPartyNode().withName(TRUSTED_PARTY_NAME_2)));

        StepVerifier.create(repository.findByOrganizationIdentifier(ORGANIZATION_IDENTIFIER))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception);
              assertInstanceOf(ConflictException.class, exception);
              assertEquals(
                  "More than one trusted party was found for organization with identifier '" + ORGANIZATION_IDENTIFIER + "'.",
                  exception.getMessage());

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("maps a trusted party lookup failure to an internal application exception")
      void findByOrganizationIdentifier_mapsTrustedPartyLookupFailureToInternalApplicationException() {
        final String MESSAGE = "Trusted party lookup failed.";
        when(client.findByOrganizationIdentifier(ORGANIZATION_IDENTIFIER))
            .thenReturn(Flux.error(() -> new OptimisticLockingFailureException(MESSAGE)));

        StepVerifier.create(
            repository.findByOrganizationIdentifier(ORGANIZATION_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should map the trusted party lookup failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Failed to find trusted party for organization with identifier '" + ORGANIZATION_IDENTIFIER + "'.",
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
  @DisplayName("findUrlByOrganizationIdentifier")
  class FindUrlByOrganizationIdentifier {
    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @Test
      @DisplayName("finds the trusted party URL for the organization")
      void findUrlByOrganizationIdentifier_emitsUrl() {
        when(client.findIdByOrganizationIdentifier(ORGANIZATION_IDENTIFIER)).thenReturn(Flux.just(TRUSTED_PARTY_ID));
        when(client.findUrlById(TRUSTED_PARTY_ID)).thenReturn(Mono.just(TRUSTED_PARTY_URL));

        StepVerifier.create(
            repository.findUrlByOrganizationIdentifier(ORGANIZATION_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should emit the trusted party URL"))
            .expectNext(TRUSTED_PARTY_URL)
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {
      @Test
      @DisplayName("signals not found when no trusted party ID is found for the organization identifier")
      void findUrlByOrganizationIdentifier_signalsNotFoundWhenIdDoesNotExist() {
        when(client.findIdByOrganizationIdentifier(ORGANIZATION_IDENTIFIER)).thenReturn(Flux.empty());

        StepVerifier.create(repository.findUrlByOrganizationIdentifier(ORGANIZATION_IDENTIFIER))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception);
              assertInstanceOf(NotFoundException.class, exception);
              assertEquals(
                  "Trusted party for organization with identifier '" + ORGANIZATION_IDENTIFIER + "' was not found.",
                  exception.getMessage());

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("signals a conflict when multiple trusted parties are associated with the organization")
      void findUrlByOrganizationIdentifier_signalsConflictWhenMultipleIdsExist() {
        when(client.findIdByOrganizationIdentifier(ORGANIZATION_IDENTIFIER))
            .thenReturn(Flux.just(TRUSTED_PARTY_ID, TRUSTED_PARTY_ID_2));

        StepVerifier.create(repository.findUrlByOrganizationIdentifier(ORGANIZATION_IDENTIFIER))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception);
              assertInstanceOf(ConflictException.class, exception);
              assertEquals(
                  "More than one trusted party was found for organization with identifier '" + ORGANIZATION_IDENTIFIER + "'.",
                  exception.getMessage());

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("signals not found when the trusted party URL does not exist")
      void findUrlByOrganizationIdentifier_signalsNotFoundWhenUrlDoesNotExist() {
        when(client.findIdByOrganizationIdentifier(ORGANIZATION_IDENTIFIER)).thenReturn(Flux.just(TRUSTED_PARTY_ID));
        when(client.findUrlById(TRUSTED_PARTY_ID)).thenReturn(Mono.empty());

        StepVerifier.create(repository.findUrlByOrganizationIdentifier(ORGANIZATION_IDENTIFIER))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception);
              assertInstanceOf(NotFoundException.class, exception);
              assertEquals(
                  "Trusted party URL for organization with identifier '" + ORGANIZATION_IDENTIFIER + "' was not found.",
                  exception.getMessage());

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("maps a trusted party ID lookup failure to an internal application exception")
      void findUrlByOrganizationIdentifier_mapsTrustedPartyIdLookupFailureToInternalApplicationException() {
        final String MESSAGE = "Trusted party ID lookup failed.";
        when(client.findIdByOrganizationIdentifier(ORGANIZATION_IDENTIFIER))
            .thenReturn(Flux.error(() -> new OptimisticLockingFailureException(MESSAGE)));

        StepVerifier.create(
            repository.findUrlByOrganizationIdentifier(ORGANIZATION_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should map the trusted party ID lookup failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Failed to find trusted party URL for organization with identifier '" + ORGANIZATION_IDENTIFIER + "'.",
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

  private static TrustedPartyNode trustedPartyNode() {
    return new TrustedPartyNode(
        TRUSTED_PARTY_NAME,
        TRUSTED_PARTY_CERTIFICATE,
        TRUSTED_PARTY_URL,
        true,
        true,
        false);
  }

  private void assertTrustedParty(TrustedParty actual) {
    assertEquals(TRUSTED_PARTY_NAME, actual.getId(), "should have the exact name");
    assertEquals(TRUSTED_PARTY_CERTIFICATE, actual.getClientCertificate(), "should have the exact client certificate");
    assertEquals(TRUSTED_PARTY_URL, actual.getUrl().orElseThrow(), "should have the exact URL");
    assertEquals(true, actual.getIsChecked(), "should be checked");
    assertEquals(true, actual.getIsValid(), "should be valid");
    assertEquals(false, actual.getIsDefault(), "should not be the default trusted party");
  }
}
