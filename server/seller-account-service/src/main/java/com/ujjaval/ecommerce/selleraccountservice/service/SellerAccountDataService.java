package com.ujjaval.ecommerce.selleraccountservice.service;

import com.ujjaval.ecommerce.selleraccountservice.dto.*;
import com.ujjaval.ecommerce.selleraccountservice.entity.nosql.SellerAccountNotification;
import com.ujjaval.ecommerce.selleraccountservice.entity.nosql.SellerMessageDetails;
import com.ujjaval.ecommerce.selleraccountservice.entity.nosql.SellerReview;
import com.ujjaval.ecommerce.selleraccountservice.entity.sql.SellerInfo;

import java.util.List;
import java.util.Map;

public interface SellerAccountDataService {

    SellerInfo createSeller(String username, CreateSellerRequest request);

    SellerInfo findSellerById(int sellerId);

    SellerInfo findSellerByUsername(String username);

    SellerInfo updateSeller(int sellerId, String username, CreateSellerRequest request);

    SellerReview addReview(int sellerId, String reviewer, ReviewRequest request);

    List<SellerReview> getReviews(int sellerId);

    SellerAccountNotification addNotification(int sellerId, NotificationRequest request);

    List<SellerAccountNotification> getNotifications(int sellerId, String username);

    MessageResponse sendMessage(int sellerId, String sender, MessageRequest request);

    Map<String, List<SellerMessageDetails>> getMessageThreads(int sellerId, String username);
}
