package com.sysadminanywhere.repository;

import com.sysadminanywhere.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

    @Modifying
    @Transactional
    @Query(value = "INSERT INTO users (username) VALUES (:username) ON CONFLICT (username) DO NOTHING",
            nativeQuery = true)
    void createIfAbsent(@Param("username") String username);

    Optional<User> findByUsername(String username);
}