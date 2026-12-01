package org.commonprovenance.framework.store.support.trustedParty;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;

import java.time.LocalDateTime;

import org.commonprovenance.framework.store.support.fixture.OrganizationData;
import org.commonprovenance.framework.store.support.fixture.ProvDocumentFixture;
import org.commonprovenance.framework.store.support.fixture.TrustedPartyFixture;
import org.commonprovenance.framework.store.model.GraphFormat;
import org.commonprovenance.framework.store.model.GraphType;
import org.commonprovenance.framework.store.web.trustedParty.dto.form.IssueTokenFormDTO;
import org.commonprovenance.framework.store.web.trustedParty.dto.form.RegisterOrganizationFormDTO;
import org.commonprovenance.framework.store.web.trustedParty.dto.form.UpdateOrganizationFormDTO;
import org.commonprovenance.framework.store.web.trustedParty.dto.response.ErrorResponseDTO;
import org.commonprovenance.framework.store.web.trustedParty.dto.response.OrganizationResponseDTO;
import org.commonprovenance.framework.store.web.trustedParty.dto.response.TokenResponseDTO;
import org.commonprovenance.framework.store.web.trustedParty.dto.response.TrustedPartyResponseDTO;
import org.springframework.http.HttpStatus;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.MappingBuilder;

import tools.jackson.databind.json.JsonMapper;

public class TrustedPartyStub {

  private static final String API = "/api/v1";
  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  private final WireMockServer wireMock;

  public TrustedPartyStub(WireMockServer wireMock) {
    this.wireMock = wireMock;
  }

  public void providesItsInfo() {
    wireMock.stubFor(get(urlPathEqualTo(API + "/info"))
        .willReturn(json(200, new TrustedPartyResponseDTO(TrustedPartyFixture.NAME, TrustedPartyFixture.CERTIFICATE))));
  }

  public void doesNotKnow(OrganizationData organization) {
    wireMock.stubFor(get(urlPathEqualTo(API + "/organizations/" + organization.id()))
        .willReturn(json(404, new ErrorResponseDTO(
            LocalDateTime.of(2026, 11, 15, 12, 0),
            HttpStatus.NOT_FOUND,
            "Organization with id '" + organization.id() + "' not found",
            API + "/organizations/" + organization.id()))));
  }

  public void knows(OrganizationData organization) {
    wireMock.stubFor(get(urlPathEqualTo(API + "/organizations/" + organization.id()))
        .willReturn(json(200, new OrganizationResponseDTO(organization.id(), organization.clientCertificate()))));
  }

  public void acceptsRegistrationOf(OrganizationData organization) {
    wireMock.stubFor(post(urlPathEqualTo(API + "/organizations/" + organization.id()))
        .withRequestBody(equalToJson(registrationOf(organization)))
        .willReturn(aResponse().withStatus(201)));
  }

  public void acceptsCertificateUpdateOf(OrganizationData organization) {
    wireMock.stubFor(put(urlPathEqualTo(API + "/organizations/" + organization.id() + "/certs"))
        .withRequestBody(equalToJson(certificateUpdateOf(organization)))
        .willReturn(aResponse().withStatus(201)));
  }

  public void issuesGraphTokenFor(ProvDocumentFixture document, String token) {
    wireMock.stubFor(issueToken()
        .withRequestBody(equalToJson(MAPPER.writeValueAsString(new IssueTokenFormDTO(
            document.organizationId(),
            document.base64(),
            GraphFormat.JSON,
            document.signature(),
            GraphType.GRAPH,
            "${json-unit.any-string}"))))
        .willReturn(json(201, new TokenResponseDTO(token))));
  }

  public void issuesDomainSpecificTokenFor(ProvDocumentFixture document, String token) {
    issuesTokenForPartOf(document, "DOMAIN_SPECIFIC", token);
  }

  public void issuesBackboneTokenFor(ProvDocumentFixture document, String token) {
    issuesTokenForPartOf(document, "BACKBONE", token);
  }

  public void issuesMetaTokenFor(ProvDocumentFixture document, String token) {
    issuesTokenForPartOf(document, "META", token);
  }

  private void issuesTokenForPartOf(ProvDocumentFixture document, String graphType, String token) {
    wireMock.stubFor(issueToken()
        .withRequestBody(matchingJsonPath("$.organizationId", equalTo(document.organizationId())))
        .withRequestBody(matchingJsonPath("$.graphType", equalTo(graphType)))
        .willReturn(json(201, new TokenResponseDTO(token))));
  }

  private static MappingBuilder issueToken() {
    return post(urlPathEqualTo(API + "/issueToken"));
  }

  private static String registrationOf(OrganizationData organization) {
    return MAPPER.writeValueAsString(new RegisterOrganizationFormDTO(organization.id(), organization.clientCertificate(), organization.intermediateCertificates()));
  }

  private static String certificateUpdateOf(OrganizationData organization) {
    return MAPPER.writeValueAsString(new UpdateOrganizationFormDTO(organization.id(), organization.clientCertificate(), organization.intermediateCertificates()));
  }

  private static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder json(int status, Object body) {
    return okJson(MAPPER.writeValueAsString(body)).withStatus(status);
  }
}
