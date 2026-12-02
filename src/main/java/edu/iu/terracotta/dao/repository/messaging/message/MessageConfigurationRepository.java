package edu.iu.terracotta.dao.repository.messaging.message;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import edu.iu.terracotta.dao.entity.messaging.message.MessageConfiguration;
import edu.iu.terracotta.dao.model.enums.messaging.MessageStatus;

@SuppressWarnings({"PMD.MethodNamingConventions"})
public interface MessageConfigurationRepository extends JpaRepository<MessageConfiguration, Long> {

    Optional<MessageConfiguration> findByUuid(UUID uuid);
    Optional<MessageConfiguration> findByMessage_Id(long messageId);
    Optional<MessageConfiguration> findByUuidAndMessage_Uuid(UUID uuid, UUID messageUuid);
    Optional<MessageConfiguration> findByUuidAndMessage_UuidAndMessage_Container_Owner_LmsUserId(UUID uuid, UUID messageUuid, String lmsUserId);

    /**
     * Moves the message's status from one value to another only if it still has the first one, so
     * when two callers race to change it (e.g. two scheduler runs claiming a READY message) only
     * one of them does.
     *
     * @return the number of rows updated; 0 when the message no longer had the expected status
     */
    @Modifying
    @Transactional
    @Query("UPDATE MessageConfiguration c SET c.status = :to, c.version = c.version + 1, c.updatedAt = CURRENT_TIMESTAMP WHERE c.message.id = :messageId AND c.status = :from")
    int updateStatusIfCurrent(@Param("messageId") long messageId, @Param("from") MessageStatus from, @Param("to") MessageStatus to);

    @Modifying
    @Transactional
    @Query("UPDATE MessageConfiguration c SET c.status = :status, c.version = c.version + 1, c.updatedAt = CURRENT_TIMESTAMP WHERE c.message.id = :messageId")
    int updateStatus(@Param("messageId") long messageId, @Param("status") MessageStatus status);

}
