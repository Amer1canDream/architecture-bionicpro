package com.bionicpro.auth.repo;

import com.bionicpro.auth.model.YandexProfile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface YandexProfileRepository extends JpaRepository<YandexProfile, String> {
}
