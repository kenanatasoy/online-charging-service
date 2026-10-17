package com.kenanatasoy.charging.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface SessionJpaRepository extends JpaRepository<SessionEntity, String> {}
