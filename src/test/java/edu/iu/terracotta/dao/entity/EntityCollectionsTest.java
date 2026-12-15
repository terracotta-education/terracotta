package edu.iu.terracotta.dao.entity;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import edu.iu.terracotta.connectors.generic.dao.entity.api.ApiScope;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiContextEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiLinkEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiUserEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.PlatformDeployment;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.ToolDeployment;
import edu.iu.terracotta.dao.entity.integrations.Integration;
import edu.iu.terracotta.dao.entity.integrations.IntegrationClient;
import edu.iu.terracotta.dao.entity.integrations.IntegrationToken;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.OneToMany;

/**
 * An entity made in code, rather than loaded from the database, used to have null collections, so
 * code that read one (e.g. a submission just started at a student's launch) threw a
 * NullPointerException. Every way of making one now starts each collection empty.
 */
public class EntityCollectionsTest {

    static Stream<Object> newEntities() {
        ToolDeployment toolDeployment = new ToolDeployment();
        LtiContextEntity context = new LtiContextEntity("context", toolDeployment, "title", "{}");

        return Stream.of(
            new Submission(), Submission.builder().build(),
            new QuestionSubmission(), QuestionSubmission.builder().build(),
            new Assessment(), Assessment.builder().build(),
            new Experiment(), Experiment.builder().build(),
            new Exposure(), Exposure.builder().build(),
            new Outcome(), Outcome.builder().build(),
            new Feature(), Feature.builder().build(),
            new Integration(), Integration.builder().build(),
            new IntegrationClient(), IntegrationClient.builder().build(),
            new IntegrationToken(), IntegrationToken.builder().build(),
            new ApiScope(), ApiScope.builder().build(),
            new PlatformDeployment(), PlatformDeployment.builder().build(),
            toolDeployment, ToolDeployment.builder().build(),
            new LtiContextEntity(), LtiContextEntity.builder().build(),
            context,
            new LtiContextEntity("context", toolDeployment, "title", "memberships", "lineitems", "{}"),
            new LtiLinkEntity(), LtiLinkEntity.builder().build(),
            new LtiLinkEntity("link", context, "title"),
            new LtiUserEntity(), LtiUserEntity.builder().build(),
            new LtiUserEntity("user", new Date(), null)
        );
    }

    @ParameterizedTest
    @MethodSource("newEntities")
    public void testANewEntityStartsWithEmptyCollections(Object entity) throws IllegalAccessException {
        List<Field> collections = collectionFields(entity.getClass());

        assertFalse(collections.isEmpty(), entity.getClass().getSimpleName() + " has no collections to check");

        for (Field field : collections) {
            field.setAccessible(true);
            assertNotNull(field.get(entity), entity.getClass().getSimpleName() + "." + field.getName() + " is null");
        }
    }

    private static List<Field> collectionFields(Class<?> type) {
        List<Field> fields = new ArrayList<>();

        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                boolean mapped = field.isAnnotationPresent(OneToMany.class) || field.isAnnotationPresent(ManyToMany.class);

                if (mapped && Collection.class.isAssignableFrom(field.getType())) {
                    fields.add(field);
                }
            }
        }

        return fields;
    }

}
