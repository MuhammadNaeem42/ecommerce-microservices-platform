package com.ujjaval.ecommerce.authenticationservice.service;

import com.ujjaval.ecommerce.authenticationservice.dao.UserInfoRepository;
import com.ujjaval.ecommerce.authenticationservice.entity.UserInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthDataServiceImpl implements AuthDataService {

    @Autowired
    private UserInfoRepository userInfoRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    public UserInfo findByUsername(String username) {
        return userInfoRepository.findByUsername(username).orElse(null);
    }

    public UserInfo findByEmail(String email) {
        return userInfoRepository.findByEmail(email).orElse(null);
    }

    public void createUserProfile(UserInfo userInfo) {
        userInfoRepository.createUserProfile(userInfo.getUsername(),
                userInfo.getFirstName(), userInfo.getLastName(),
                userInfo.getEmail(), passwordEncoder.encode(userInfo.getPassword()));
    }

    public void updateEncodedPassword(String username, String encodedPassword) {
        userInfoRepository.updatePassword(username, encodedPassword);
    }
}
