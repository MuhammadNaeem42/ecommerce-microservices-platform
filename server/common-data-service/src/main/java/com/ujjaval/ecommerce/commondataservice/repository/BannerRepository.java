package com.ujjaval.ecommerce.commondataservice.repository;

import com.ujjaval.ecommerce.commondataservice.entity.Banner;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BannerRepository extends JpaRepository<Banner, Long> {

    List<Banner> findAllByOrderByPositionAscIdAsc();

    List<Banner> findByActiveTrueOrderByPositionAscIdAsc();
}
