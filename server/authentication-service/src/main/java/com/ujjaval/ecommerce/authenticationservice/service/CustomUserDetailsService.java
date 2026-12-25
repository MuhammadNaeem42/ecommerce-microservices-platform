package com.ujjaval.ecommerce.authenticationservice.service;

import com.ujjaval.ecommerce.authenticationservice.entity.UserInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsPasswordService;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Collections;

@Service
public class CustomUserDetailsService implements UserDetailsService, UserDetailsPasswordService {

    @Autowired
    private AuthDataService authDataService;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        UserInfo userInfo = authDataService.findByUsername(username);
        if (userInfo == null) {
            throw new UsernameNotFoundException("Username does not exist.");
        }
        return new User(userInfo.getUsername(), userInfo.getPassword(), Collections.emptyList());
    }

    /** Called by Spring Security after a successful login with a legacy MD5 hash. */
    @Override
    public UserDetails updatePassword(UserDetails user, String newEncodedPassword) {
        authDataService.updateEncodedPassword(user.getUsername(), newEncodedPassword);
        return User.withUserDetails(user).password(newEncodedPassword).build();
    }
}
