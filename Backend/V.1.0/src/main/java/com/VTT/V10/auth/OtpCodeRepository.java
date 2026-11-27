package com.VTT.V10.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OtpCodeRepository extends JpaRepository<OtpCode, UUID> {

    Optional<OtpCode> findTopByPhoneNumberAndPurposeAndUsedAtIsNullOrderByCreatedAtDesc(
            String phoneNumber,
            OtpCode.OtpPurpose purpose
    );

    long countByPhoneNumberAndCreatedAtAfter(String phoneNumber, LocalDateTime since);

    long countByIpAddressAndCreatedAtAfter(String ipAddress, LocalDateTime since);

    @Modifying
    @Transactional
    @Query("UPDATE OtpCode o SET o.usedAt = :now WHERE o.phoneNumber = :phone AND o.purpose = :purpose AND o.usedAt IS NULL")
    void invalidatePreviousCodes(
            @Param("phone") String phone,
            @Param("purpose") OtpCode.OtpPurpose purpose,
            @Param("now") LocalDateTime now
    );

    @Modifying
    @Transactional
    @Query("DELETE FROM OtpCode o WHERE o.expiresAt < :cutoff")
    int deleteExpiredOlderThan(@Param("cutoff") LocalDateTime cutoff);
}