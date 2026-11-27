package com.datingapp.profile;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

interface InterestRepository extends JpaRepository<Interest, Long> {

    List<Interest> findByActiveTrueOrderByCategoryAscNameAsc();

    List<Interest> findByIdInAndActiveTrue(Collection<Long> ids);

    @Query("""
            select i from Interest i
            where i.id in (select ui.interestId from UserInterest ui where ui.userId = :userId)
            order by i.name""")
    List<Interest> findSelectedBy(@Param("userId") UUID userId);

    @Query("select count(ui) from UserInterest ui where ui.userId = :userId")
    long countSelectedBy(@Param("userId") UUID userId);

    @Query(value = "INSERT INTO interests (name, category, active) VALUES (:name, :category, :active) RETURNING id",
            nativeQuery = true)
    Long insertInterest(@Param("name") String name, @Param("category") String category, @Param("active") boolean active);

    @Modifying
    @Query(value = "UPDATE interests SET name = :name, category = :category, active = :active WHERE id = :id",
            nativeQuery = true)
    int updateInterest(@Param("id") long id, @Param("name") String name, @Param("category") String category,
                       @Param("active") boolean active);
}

