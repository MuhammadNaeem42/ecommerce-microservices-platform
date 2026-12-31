package com.dosh.ecommerce.selleraccountservice.repository;

import com.dosh.ecommerce.selleraccountservice.entity.DocumentKind;
import com.dosh.ecommerce.selleraccountservice.entity.ShopDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ShopDocumentRepository extends JpaRepository<ShopDocument, Long> {

    List<ShopDocument> findByShopIdOrderByUploadedAtAscIdAsc(Long shopId);

    Optional<ShopDocument> findByIdAndShopId(Long id, Long shopId);

    long countByShopId(Long shopId);

    boolean existsByShopIdAndKind(Long shopId, DocumentKind kind);
}
