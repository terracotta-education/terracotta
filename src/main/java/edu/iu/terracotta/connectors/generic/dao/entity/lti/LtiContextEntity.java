package edu.iu.terracotta.connectors.generic.dao.entity.lti;

import org.apache.commons.lang3.StringUtils;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import edu.iu.terracotta.connectors.generic.dao.entity.UuidAwareEntity;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
@Table(name = "lti_context",
    uniqueConstraints = {
        @UniqueConstraint(columnNames = { "context_key", "deployment_id" })
    }
)
public class LtiContextEntity extends UuidAwareEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(
        name = "context_id",
        nullable = false
    )
    private long contextId;

    // per LTI 1.3, the 'Context.id' claim must not be more than 255 characters
    // in length.
    @Column(
        name = "context_key",
        nullable = false,
        length = 255
    )
    private String contextKey;

    @Column(length = 4096)
    private String title;

    @Column(length = 4096)
    private String context_memberships_url;

    @Column(length = 4096)
    private String lineitems;

    @Lob
    @Column
    private String json;

    @Lob
    @Column
    private String settings;

    private Instant lastParticipantSync;

    @ManyToOne(
        fetch = FetchType.EAGER,
        optional = false
    )
    @JoinColumn(
        name = "deployment_id",
        referencedColumnName = "deployment_id",
        nullable = false
    )
    private ToolDeployment toolDeployment;

    @Builder.Default
    @OneToMany(mappedBy = "context")
    private Set<LtiLinkEntity> links = new HashSet<>();

    @Builder.Default
    @OneToMany(mappedBy = "context")
    private Set<LtiMembershipEntity> memberships = new HashSet<>();

    public LtiContextEntity(String contextKey, ToolDeployment toolDeployment, String title, String json) {
        // the no-args constructor sets the collections' @Builder.Default starting values
        this();

        if (!StringUtils.isNotBlank(contextKey)) {
            throw new AssertionError();
        }

        if (toolDeployment == null) {
            throw new AssertionError();
        }

        this.contextKey = contextKey;
        this.toolDeployment = toolDeployment;
        this.title = title;
        this.json = json;
    }

    public LtiContextEntity(String contextKey, ToolDeployment toolDeployment, String title, String contextMembershipsUrl, String lineitems, String json) {
        // the no-args constructor sets the collections' @Builder.Default starting values
        this();

        if (!StringUtils.isNotBlank(contextKey)) {
            throw new AssertionError();
        }

        if (toolDeployment == null) {
            throw new AssertionError();
        }

        this.contextKey = contextKey;
        this.toolDeployment = toolDeployment;
        this.title = title;
        this.context_memberships_url = contextMembershipsUrl;
        this.lineitems = lineitems;
        this.json = json;
    }

}
