package com.ujjaval.ecommerce.selleraccountservice.service;

import com.ujjaval.ecommerce.selleraccountservice.dao.nosql.SellerBulkInfoRepository;
import com.ujjaval.ecommerce.selleraccountservice.dao.sql.SellerInfoRepository;
import com.ujjaval.ecommerce.selleraccountservice.dto.*;
import com.ujjaval.ecommerce.selleraccountservice.entity.nosql.*;
import com.ujjaval.ecommerce.selleraccountservice.entity.sql.SellerInfo;
import com.ujjaval.ecommerce.selleraccountservice.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class SellerAccountDataServiceImpl implements SellerAccountDataService {

    private final SellerInfoRepository sellerInfoRepository;
    private final SellerBulkInfoRepository sellerBulkInfoRepository;

    public SellerAccountDataServiceImpl(SellerInfoRepository sellerInfoRepository,
                                        SellerBulkInfoRepository sellerBulkInfoRepository) {
        this.sellerInfoRepository = sellerInfoRepository;
        this.sellerBulkInfoRepository = sellerBulkInfoRepository;
    }

    @Override
    @Transactional
    public SellerInfo createSeller(String username, CreateSellerRequest request) {
        if (sellerInfoRepository.findByUsername(username).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "You already have a seller account.");
        }
        SellerInfo seller = new SellerInfo();
        seller.setUsername(username);
        seller.setCompanyName(request.getCompanyName().trim());
        seller.setAccountType(request.getAccountType() == null ? 0 : request.getAccountType());
        seller.setLastLoginTime(Instant.now());
        seller = sellerInfoRepository.save(seller);

        sellerBulkInfoRepository.save(new SellerBulkInfo(seller.getId()));
        return seller;
    }

    @Override
    public SellerInfo findSellerById(int sellerId) {
        return sellerInfoRepository.findById(sellerId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Seller " + sellerId + " does not exist."));
    }

    @Override
    @Transactional
    public SellerInfo findSellerByUsername(String username) {
        SellerInfo seller = sellerInfoRepository.findByUsername(username)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "You do not have a seller account yet."));
        seller.setLastLoginTime(Instant.now());
        return sellerInfoRepository.save(seller);
    }

    @Override
    @Transactional
    public SellerInfo updateSeller(int sellerId, String username, CreateSellerRequest request) {
        SellerInfo seller = requireOwner(sellerId, username);
        seller.setCompanyName(request.getCompanyName().trim());
        seller.setAccountType(request.getAccountType() == null ? 0 : request.getAccountType());
        return sellerInfoRepository.save(seller);
    }

    @Override
    @Transactional
    public SellerReview addReview(int sellerId, String reviewer, ReviewRequest request) {
        SellerInfo seller = findSellerById(sellerId);
        if (seller.getUsername().equals(reviewer)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You cannot review your own seller account.");
        }

        SellerBulkInfo bulk = bulkInfo(sellerId);
        SellerReview review = new SellerReview(request.getRating(),
                request.getComment() == null ? null : request.getComment().trim(), now(), reviewer);
        bulk.getSellerReview().add(review);
        sellerBulkInfoRepository.save(bulk);

        double average = bulk.getSellerReview().stream().mapToDouble(SellerReview::getRating).average().orElse(0);
        seller.setRating((float) (Math.round(average * 10) / 10.0));
        seller.setReviewCount(bulk.getSellerReview().size());
        sellerInfoRepository.save(seller);
        return review;
    }

    @Override
    public List<SellerReview> getReviews(int sellerId) {
        findSellerById(sellerId);
        return bulkInfo(sellerId).getSellerReview();
    }

    @Override
    public SellerAccountNotification addNotification(int sellerId, NotificationRequest request) {
        findSellerById(sellerId);
        SellerBulkInfo bulk = bulkInfo(sellerId);
        SellerAccountNotification notification = new SellerAccountNotification(request.getSeverityLevel() == null ? 0 : request.getSeverityLevel(), false,
                request.getNotificationMsg().trim(), now());
        bulk.getSellerAccountNotification().add(notification);
        sellerBulkInfoRepository.save(bulk);
        return notification;
    }

    @Override
    public List<SellerAccountNotification> getNotifications(int sellerId, String username) {
        requireOwner(sellerId, username);
        return bulkInfo(sellerId).getSellerAccountNotification();
    }

    @Override
    public MessageResponse sendMessage(int sellerId, String sender, MessageRequest request) {
        findSellerById(sellerId);
        SellerBulkInfo bulk = bulkInfo(sellerId);

        String threadId = request.getThreadId();
        if (threadId == null || threadId.isBlank()) {
            threadId = UUID.randomUUID().toString();
        } else if (!bulk.getSellerMessage().getMsgThreadMap().containsKey(threadId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Message thread does not exist.");
        }

        List<SellerMessageDetails> thread = bulk.getSellerMessage().thread(threadId);
        SellerMessageDetails message = new SellerMessageDetails(thread.size() + 1, 0, request.getBody().trim(),
                request.getSubject().trim(), sender, now(), false);
        thread.add(message);
        sellerBulkInfoRepository.save(bulk);
        return new MessageResponse(threadId, message);
    }

    @Override
    public Map<String, List<SellerMessageDetails>> getMessageThreads(int sellerId, String username) {
        requireOwner(sellerId, username);
        return bulkInfo(sellerId).getSellerMessage().getMsgThreadMap();
    }

    private SellerInfo requireOwner(int sellerId, String username) {
        SellerInfo seller = findSellerById(sellerId);
        if (!seller.getUsername().equals(username)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only the owner of this seller account can do that.");
        }
        return seller;
    }

    private SellerBulkInfo bulkInfo(int sellerId) {
        return sellerBulkInfoRepository.findById(sellerId).orElseGet(() -> new SellerBulkInfo(sellerId));
    }

    private static String now() {
        return Instant.now().toString();
    }
}
