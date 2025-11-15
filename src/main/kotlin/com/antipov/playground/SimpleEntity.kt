package com.antipov.playground

import jakarta.persistence.*
import org.hibernate.annotations.UuidGenerator
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository
import java.util.*

@Entity
@Table(name = "simple_entity")
class SimpleEntity {

  @Id
  @Column(name = "id")
  @GeneratedValue
  @UuidGenerator
  lateinit var id: UUID
}

@Repository
interface SimpleEntityRepository : JpaRepository<SimpleEntity, UUID>