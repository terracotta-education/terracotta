package edu.iu.terracotta.dao.entity;

import edu.iu.terracotta.connectors.generic.dao.entity.UuidAwareEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiContextEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiUserEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.PlatformDeployment;
import edu.iu.terracotta.dao.model.enums.DistributionTypes;
import edu.iu.terracotta.dao.model.enums.ExposureTypes;
import edu.iu.terracotta.dao.model.enums.ParticipationTypes;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "terr_experiment")
@JsonIgnoreProperties(ignoreUnknown = true)
public class Experiment extends UuidAwareEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long experimentId;

    private String title;
    private Timestamp started;
    private Timestamp closed;

    @Lob
    private String description;

    @Enumerated(EnumType.STRING)
    private ExposureTypes exposureType;

    @Enumerated(EnumType.STRING)
    private ParticipationTypes participationType;

    @Enumerated(EnumType.STRING)
    private DistributionTypes distributionType;

    // whether an assignment launched by a student who hasn't answered the consent form yet shows
    // them the form first (see ParticipantService.isConsentPending). Off unless the instructor
    // turns it on
    private boolean showConsentToPending;

    @ManyToOne(optional = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    @JoinColumn(
        name = "platform_deployment_key_id",
        nullable = false
    )
    private PlatformDeployment platformDeployment;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "consent_document_consent_document_id")
    private ConsentDocument consentDocument;

    // groups are paired with conditions and exposures by position, so keep them in creation order
    @Builder.Default
    @OneToMany
    @JoinColumn(name = "experiment_experiment_id")
    @OrderBy("conditionId ASC")
    private List<Condition> conditions = new ArrayList<>();

    @Builder.Default
    @OneToMany
    @JoinColumn(name = "experiment_experiment_id")
    @OrderBy("exposureId ASC")
    private List<Exposure> exposures = new ArrayList<>();

    @Builder.Default
    @OneToMany
    @JoinColumn(name = "experiment_experiment_id")
    private List<Participant> participants = new ArrayList<>();

    @ManyToOne(
        optional = false,
        fetch = FetchType.EAGER
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    @JoinColumn(
        name = "lti_context_entity_context_id",
        nullable = false
    )
    private LtiContextEntity ltiContextEntity;

    @ManyToOne
    @JoinColumn(name = "created_by")
    private LtiUserEntity createdBy;

    @Transient
    public boolean isStarted() {
        return started != null;
    }

    @Transient
    public boolean canSetExposureType() {
        return ExposureTypes.NOSET == exposureType;
    }

    @Transient
    public boolean isSingleCondition() {
        return conditions.size() == 1;
    }

}
