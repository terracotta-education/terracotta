package edu.iu.terracotta.connectors.generic.dao.repository.lti;

import java.util.UUID;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiUserEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.PlatformDeployment;

@Transactional
@SuppressWarnings({"PMD.MethodNamingConventions"})
public interface LtiUserRepository extends JpaRepository<LtiUserEntity, Long> {

    LtiUserEntity findByUuid(UUID uuid);

    LtiUserEntity findFirstByUserKeyAndPlatformDeployment(String linkKey, PlatformDeployment platformDeployment);
    List<LtiUserEntity> findAllByUserKeyInAndPlatformDeployment(Collection<String> userKeys, PlatformDeployment platformDeployment);
    LtiUserEntity findFirstByUserKeyAndPlatformDeployment_KeyId(String userKey, long keyId);
    LtiUserEntity findFirstByUserIdAndPlatformDeployment_KeyId(long userId, long keyId);
    // email is stored encrypted, so it's matched by its hash (PiiCipher.hashEmail)
    List<LtiUserEntity> findAllByEmailHashInAndPlatformDeployment_KeyId(Collection<String> emailHashes, long keyId);
    LtiUserEntity findFirstByUserId(long userId);
    Optional<LtiUserEntity> findFirstByLmsUserIdAndPlatformDeployment(String lmsUserId, PlatformDeployment platformDeployment);

    /**
     * Sets the user's LMS user ID if it has none yet, without touching entity_version, so it
     * doesn't fail a launch that is saving the same user at the same time.
     *
     * @return the number of rows updated; 0 when the user already had an LMS user ID
     */
    @Modifying
    @Query("UPDATE LtiUserEntity u SET u.lmsUserId = :lmsUserId WHERE u.userId = :userId AND u.lmsUserId IS NULL")
    int setLmsUserIdIfNull(@Param("userId") long userId, @Param("lmsUserId") String lmsUserId);

}
