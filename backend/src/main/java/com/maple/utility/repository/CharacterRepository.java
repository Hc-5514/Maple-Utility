package com.maple.utility.repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.maple.utility.entity.MapleCharacter;

public interface CharacterRepository extends JpaRepository<MapleCharacter, Long> {

	List<MapleCharacter> findByUserIdOrderBySortOrderAscIdAsc(Long userId);

	List<MapleCharacter> findByUserIdAndFavoriteTrueOrderBySortOrderAscIdAsc(Long userId);

	long countByUserIdAndFavoriteTrue(Long userId);

	Optional<MapleCharacter> findByUserIdAndOcid(Long userId, String ocid);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from MapleCharacter c where c.id = :id")
	Optional<MapleCharacter> lockForRewards(Long id);

	Optional<MapleCharacter> findByIdAndUserId(Long id, Long userId);
}
