package edu.iu.terracotta.dao.entity.integrations;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import edu.iu.terracotta.connectors.generic.dao.entity.BaseUuidEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
@Table(name = "terr_integrations_client")
public class IntegrationClient extends BaseUuidEntity {

    public static final String RETURN_URL = "%s/integrations?launch_token=%s&score=%s";

    private String name;
    private String scoreVariable;
    private String tokenVariable;
    private String previewToken;
    private boolean enabled;

    @Builder.Default
    @OneToMany(mappedBy = "client")
    private List<IntegrationConfiguration> configuration = new ArrayList<>();

}
