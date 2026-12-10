package org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import org.commonprovenance.framework.store.exceptions.NotFoundException;
import org.commonprovenance.framework.store.model.Document;
import org.commonprovenance.framework.store.model.Organization;
import org.commonprovenance.framework.store.model.TrustedParty;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.OrganizationRepository;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.model.node.OrganizationNode;
import org.commonprovenance.framework.store.persistence.finalizedProvComponent.neo4j.client.OrganizationNeo4jRepositoryClient;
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
@DisplayName("OrganizationNeo4jRepository")
class OrganizationNeo4jRepositoryTest {
  private final String ORGANIZATION_IDENTIFIER = "a87ec42f-cd1e-4640-8617-ddd1b962770c";
  private final String ORGANIZATION_IDENTIFIER_2 = "b87ec42f-cd1e-4640-8617-ddd1b962770c";
  private final String TRUSTED_PARTY_ID = "TrustedParty";
  private final String DOCUMENT_IDENTIFIER = "a45e5ccb-c486-4f77-8655-b4de9a2bac00";
  private final String CLIENT_CERTIFICATE = "client";
  private final List<String> INTERMEDIATE_CERTIFICATES = List.of("int_1", "int_2");

  @Mock
  private OrganizationNeo4jRepositoryClient client;

  @Mock
  private Organization organization;

  @Mock
  private TrustedParty trustedParty;

  @Mock
  private Document document;

  private OrganizationRepository repository;

  @BeforeEach
  void setUp() {
    repository = new OrganizationNeo4jRepository(client);
  }

  @Nested
  @DisplayName("save")
  class Save {
    @BeforeEach
    void setUp() {
      when(organization.getIdentifier()).thenReturn(ORGANIZATION_IDENTIFIER);
      when(organization.getClientCertificate()).thenReturn(CLIENT_CERTIFICATE);
      when(organization.getIntermediateCertificates()).thenReturn(INTERMEDIATE_CERTIFICATES);
    }

    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @Test
      @DisplayName("saves a new organization node and completes")
      void save_savesOrganizationNodeAndCompletes() {
        when(client.save(any(OrganizationNode.class)))
            .thenAnswer(invocation -> Mono.just(invocation.getArgument(0)));

        StepVerifier.create(
            repository.save(organization),
            StepVerifierOptions.create().scenarioName("should save the organization node"))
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
        when(client.save(any(OrganizationNode.class)))
            .thenAnswer(_ -> Mono.error(() -> new OptimisticLockingFailureException(MESSAGE)));

        StepVerifier.create(
            repository.save(organization),
            StepVerifierOptions.create().scenarioName("should map the persistence failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Organization could not be saved to the database.",
                  exception.getMessage(),
                  "should have the exact error message");

              Throwable cause = exception.getCause();
              assertNotNull(cause, "should have a cause");
              assertInstanceOf(OptimisticLockingFailureException.class, cause, "should preserve the OptimisticLockingFailureException");
              assertEquals(MESSAGE, cause.getMessage(), "should have the exact cause message");
            });
      }
    }
  }

  @Nested
  @DisplayName("update")
  class Update {
    @BeforeEach
    void setUp() {
      when(organization.getIdentifier()).thenReturn(ORGANIZATION_IDENTIFIER);
      when(organization.getClientCertificate()).thenReturn(CLIENT_CERTIFICATE);
      when(organization.getIntermediateCertificates()).thenReturn(INTERMEDIATE_CERTIFICATES);
    }

    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @Test
      @DisplayName("updates organization certificates and completes")
      void update_updatesCertificatesAndCompletes() {
        when(client.updateCertificates(
            ORGANIZATION_IDENTIFIER,
            CLIENT_CERTIFICATE,
            INTERMEDIATE_CERTIFICATES))
            .thenReturn(Mono.just(true));

        StepVerifier.create(
            repository.update(organization),
            StepVerifierOptions.create().scenarioName("should update the organization certificates"))
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {
      @Test
      @DisplayName("maps an update failure to an internal application exception")
      void update_mapsUpdateFailureToInternalApplicationException() {
        final String MESSAGE = "Update failed";
        when(client.updateCertificates(
            ORGANIZATION_IDENTIFIER,
            CLIENT_CERTIFICATE,
            INTERMEDIATE_CERTIFICATES))
            .thenReturn(Mono.error(() -> new IllegalArgumentException(MESSAGE)));

        StepVerifier.create(
            repository.update(organization),
            StepVerifierOptions.create().scenarioName("should map the update failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Organization could not be updated in the database.",
                  exception.getMessage(),
                  "should have the exact error message");

              Throwable cause = exception.getCause();
              assertNotNull(cause, "should have a cause");
              assertInstanceOf(IllegalArgumentException.class, cause, "should preserve the IllegalArgumentException");
              assertEquals(MESSAGE, cause.getMessage(), "should have the exact cause message");
            });
      }
    }
  }

  @Nested
  @DisplayName("connectTrusts")
  class ConnectTrusts {
    @BeforeEach
    void setUp() {
      when(organization.getIdentifier()).thenReturn(ORGANIZATION_IDENTIFIER);
    }

    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @BeforeEach
      void setUp() {
        when(organization.getTrustedParty()).thenReturn(Optional.of(trustedParty));
        when(trustedParty.getId()).thenReturn(TRUSTED_PARTY_ID);
      }

      @Test
      @DisplayName("creates a Trusts relationship and completes")
      void connectTrusts_createsRelationshipAndCompletes() {
        when(client.createTrustsRelationship(ORGANIZATION_IDENTIFIER, TRUSTED_PARTY_ID))
            .thenReturn(Mono.just(true));

        StepVerifier.create(
            repository.connectTrusts(organization),
            StepVerifierOptions.create().scenarioName("should connect the organization to the trusted party"))
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {
      @Test
      @DisplayName("maps a Trusts relationship failure to an internal application exception")
      void connectTrusts_mapsRelationshipFailureToInternalApplicationException() {
        final String MESSAGE = "Relationship creation failed";
        when(organization.getTrustedParty()).thenReturn(Optional.of(trustedParty));
        when(trustedParty.getId()).thenReturn(TRUSTED_PARTY_ID);
        when(client.createTrustsRelationship(ORGANIZATION_IDENTIFIER, TRUSTED_PARTY_ID))
            .thenReturn(Mono.error(() -> new IllegalArgumentException(MESSAGE)));

        StepVerifier.create(
            repository.connectTrusts(organization),
            StepVerifierOptions.create().scenarioName("should map the relationship failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Organization could not be connected to trusted party.",
                  exception.getMessage(),
                  "should have the exact error message");

              Throwable cause = exception.getCause();
              assertNotNull(cause, "should have a cause");
              assertInstanceOf(IllegalArgumentException.class, cause, "should preserve the IllegalArgumentException");
              assertEquals(MESSAGE, cause.getMessage(), "should have the exact cause message");
            });
      }

      @Test
      @DisplayName("fails when no organization identifier is present")
      void connectTrusts_failsWithoutOrgIdentifier() {
        when(organization.getIdentifier()).thenReturn(null);

        when(organization.getTrustedParty()).thenReturn(Optional.of(trustedParty));
        when(trustedParty.getId()).thenReturn(TRUSTED_PARTY_ID);

        StepVerifier.create(
            repository.connectTrusts(organization),
            StepVerifierOptions.create().scenarioName("should have no relationship to create"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Organization identifier cannot be null.",
                  exception.getMessage(),
                  "should have the exact error message");

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("fails when no trusted party is present")
      void connectTrusts_failsWithoutTrustedParty() {
        when(organization.getTrustedParty()).thenReturn(Optional.empty());

        StepVerifier.create(
            repository.connectTrusts(organization),
            StepVerifierOptions.create().scenarioName("should have no relationship to create"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Trusted party has not been loaded into the organization yet.",
                  exception.getMessage(),
                  "should have the exact error message");

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
            });
      }

      @Test
      @DisplayName("fails when no trusted party ID is present")
      void connectTrusts_failsWithoutTrustedPartyId() {
        when(organization.getTrustedParty()).thenReturn(Optional.of(trustedParty));
        when(trustedParty.getId()).thenReturn(null);

        StepVerifier.create(
            repository.connectTrusts(organization),
            StepVerifierOptions.create().scenarioName("should have no relationship to create"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Trusted party name cannot be null.",
                  exception.getMessage(),
                  "should have the exact error message");

              Throwable cause = exception.getCause();
              assertNull(cause, "should not have a cause");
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
      @DisplayName("finds and emits the organization")
      void findByIdentifier_emitsOrganization() {
        OrganizationNode organizationNode = new OrganizationNode(
            ORGANIZATION_IDENTIFIER,
            CLIENT_CERTIFICATE,
            INTERMEDIATE_CERTIFICATES);

        when(client.getByIdentifier(ORGANIZATION_IDENTIFIER))
            .thenReturn(Flux.just(organizationNode));

        StepVerifier.create(
            repository.findByIdentifier(ORGANIZATION_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should emit the organization"))
            .assertNext(actual -> {
              assertInstanceOf(Organization.class, actual, "should emit an Organization");
              assertEquals(ORGANIZATION_IDENTIFIER, actual.getIdentifier(), "should have the exact identifier");
              assertEquals(CLIENT_CERTIFICATE, actual.getClientCertificate(), "should have the exact client certificate");
              assertEquals(INTERMEDIATE_CERTIFICATES, actual.getIntermediateCertificates(), "should have the exact intermediate certificates");
            })
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {
      @Test
      @DisplayName("signals not found when no organization node exists for the identifier")
      void findByIdentifier_signalsNotFoundWhenNoOrganizationExists() {
        when(client.getByIdentifier(ORGANIZATION_IDENTIFIER))
            .thenReturn(Flux.empty());

        StepVerifier.create(
            repository.findByIdentifier(ORGANIZATION_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should fail because no organization exists"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(NotFoundException.class, exception, "should be a NotFoundException");
              assertEquals(
                  "Organization with identifier '" + ORGANIZATION_IDENTIFIER + "' was not found.",
                  exception.getMessage(),
                  "should have the exact error message");
              assertNull(exception.getCause(), "should not have a cause");
            });
      }

      @Test
      @DisplayName("signals a conflict when multiple organization nodes exist for the identifier")
      void findByIdentifier_signalsConflictWhenMultipleOrganizationsExist() {
        OrganizationNode organizationNode1 = new OrganizationNode(
            ORGANIZATION_IDENTIFIER,
            CLIENT_CERTIFICATE,
            INTERMEDIATE_CERTIFICATES);
        OrganizationNode organizationNode2 = organizationNode1.withIdentifier(ORGANIZATION_IDENTIFIER_2);

        when(client.getByIdentifier(ORGANIZATION_IDENTIFIER))
            .thenReturn(Flux.just(organizationNode1, organizationNode2));

        StepVerifier.create(
            repository.findByIdentifier(ORGANIZATION_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should fail because multiple organizations exist"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(ConflictException.class, exception, "should be a ConflictException");
              assertEquals(
                  "More than one organization has identifier '" + ORGANIZATION_IDENTIFIER + "'.",
                  exception.getMessage(),
                  "should have the exact error message");
              assertNull(exception.getCause(), "should not have a cause");
            });
      }

      @Test
      @DisplayName("maps an organization lookup failure to an internal application exception")
      void findByIdentifier_mapsLookupFailureToInternalApplicationException() {
        final String MESSAGE = "Lookup failed";
        when(client.getByIdentifier(ORGANIZATION_IDENTIFIER))
            .thenReturn(Flux.error(() -> new IllegalArgumentException(MESSAGE)));

        StepVerifier.create(
            repository.findByIdentifier(ORGANIZATION_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should map the organization lookup failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Search for organization with identifier '" + ORGANIZATION_IDENTIFIER + "' failed.",
                  exception.getMessage(),
                  "should have the exact error message");

              Throwable cause = exception.getCause();
              assertNotNull(cause, "should have a cause");
              assertInstanceOf(IllegalArgumentException.class, cause, "should preserve the IllegalArgumentException");
              assertEquals(MESSAGE, cause.getMessage(), "should have the exact cause message");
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
      @DisplayName("emits true when exactly one organization exists")
      void existsByIdentifier_emitsTrueWhenOrganizationExists() {
        when(client.countByIdentifier(ORGANIZATION_IDENTIFIER))
            .thenReturn(Mono.just(1));

        StepVerifier.create(
            repository.existsByIdentifier(ORGANIZATION_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should emit true"))
            .assertNext(exists -> assertTrue(exists, "should emit true"))
            .verifyComplete();
      }

      @Test
      @DisplayName("emits false when no organization exists")
      void existsByIdentifier_emitsFalseWhenOrganizationDoesNotExist() {
        when(client.countByIdentifier(ORGANIZATION_IDENTIFIER))
            .thenReturn(Mono.just(0));

        StepVerifier.create(
            repository.existsByIdentifier(ORGANIZATION_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should emit false"))
            .assertNext(exists -> assertFalse(exists, "should emit false"))
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {
      @Test
      @DisplayName("signals a conflict when multiple organizations exist for the identifier")
      void existsByIdentifier_signalsConflictWhenMultipleOrganizationsExist() {
        when(client.countByIdentifier(ORGANIZATION_IDENTIFIER))
            .thenReturn(Mono.just(3));

        StepVerifier.create(
            repository.existsByIdentifier(ORGANIZATION_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should reject multiple matching organizations"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(ConflictException.class, exception, "should be a ConflictException");
              assertEquals(
                  "More than one organization has identifier '" + ORGANIZATION_IDENTIFIER + "'.",
                  exception.getMessage(),
                  "should have the exact error message");
              assertNull(exception.getCause(), "should not have a cause");
            });
      }

      @Test
      @DisplayName("maps an existence check failure to an internal application exception")
      void existsByIdentifier_mapsFailureToInternalApplicationException() {
        final String MESSAGE = "Count failed";
        when(client.countByIdentifier(ORGANIZATION_IDENTIFIER))
            .thenReturn(Mono.error(() -> new IllegalArgumentException(MESSAGE)));

        StepVerifier.create(
            repository.existsByIdentifier(ORGANIZATION_IDENTIFIER),
            StepVerifierOptions.create().scenarioName("should map the existence check failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Organization existence validation for identifier '" + ORGANIZATION_IDENTIFIER + "' failed.",
                  exception.getMessage(),
                  "should have the exact error message");

              Throwable cause = exception.getCause();
              assertNotNull(cause, "should have a cause");
              assertInstanceOf(IllegalArgumentException.class, cause, "should preserve the IllegalArgumentException");
              assertEquals(MESSAGE, cause.getMessage(), "should have the exact cause message");
            });
      }
    }
  }

  @Nested
  @DisplayName("connectOwns")
  class ConnectOwns {
    @Nested
    @DisplayName("Happy path")
    class HappyPath {
      @BeforeEach
      void setUp() {
        when(document.getIdentifier()).thenReturn(Either.right(DOCUMENT_IDENTIFIER));
      }

      @Test
      @DisplayName("creates an Owns relationship and completes")
      void connectOwns_createsRelationshipAndCompletes() {
        when(client.createOwnsRelationship(ORGANIZATION_IDENTIFIER, DOCUMENT_IDENTIFIER))
            .thenReturn(Mono.just(true));

        StepVerifier.create(
            repository.connectOwns(ORGANIZATION_IDENTIFIER).apply(document),
            StepVerifierOptions.create().scenarioName("should connect the organization to the document"))
            .verifyComplete();
      }
    }

    @Nested
    @DisplayName("Error path")
    class ErrorPath {

      @Test
      @DisplayName("maps an Owns relationship failure to an internal application exception")
      void connectOwns_mapsRelationshipFailureToInternalApplicationException() {
        final String MESSAGE = "connect failed";

        when(document.getIdentifier()).thenReturn(Either.right(DOCUMENT_IDENTIFIER));

        when(client.createOwnsRelationship(ORGANIZATION_IDENTIFIER, DOCUMENT_IDENTIFIER))
            .thenReturn(Mono.error(() -> new IllegalArgumentException(MESSAGE)));

        StepVerifier.create(
            repository.connectOwns(ORGANIZATION_IDENTIFIER).apply(document),
            StepVerifierOptions.create().scenarioName("should map the Owns relationship failure"))
            .verifyErrorSatisfies(exception -> {
              assertInstanceOf(ApplicationException.class, exception, "should be an ApplicationException");
              assertInstanceOf(InternalApplicationException.class, exception, "should be an InternalApplicationException");
              assertEquals(
                  "Organization could not be connected to document.",
                  exception.getMessage(),
                  "should have the exact error message");

              Throwable cause = exception.getCause();
              assertNotNull(cause, "should have a cause");
              assertInstanceOf(IllegalArgumentException.class, cause, "should preserve the IllegalArgumentException");
              assertEquals(MESSAGE, cause.getMessage(), "should have the exact cause message");
            });
      }
    }
  }
}
