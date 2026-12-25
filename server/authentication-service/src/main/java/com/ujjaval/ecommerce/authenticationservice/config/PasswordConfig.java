package com.ujjaval.ecommerce.authenticationservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

@Configuration
public class PasswordConfig {

    /**
     * New passwords are hashed with BCrypt. Accounts created before this change stored an unsalted MD5
     * hex digest; those still verify, and {@link #upgradeEncoding} makes Spring Security re-hash them with
     * BCrypt the first time the user signs in successfully.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new LegacyMd5AwarePasswordEncoder(new BCryptPasswordEncoder());
    }

    static final class LegacyMd5AwarePasswordEncoder implements PasswordEncoder {

        private static final Pattern MD5_HEX = Pattern.compile("^[a-f0-9]{32}$");

        private final BCryptPasswordEncoder bcrypt;

        LegacyMd5AwarePasswordEncoder(BCryptPasswordEncoder bcrypt) {
            this.bcrypt = bcrypt;
        }

        @Override
        public String encode(CharSequence rawPassword) {
            return bcrypt.encode(rawPassword);
        }

        @Override
        public boolean matches(CharSequence rawPassword, String encodedPassword) {
            if (rawPassword == null || encodedPassword == null) {
                return false;
            }
            if (MD5_HEX.matcher(encodedPassword).matches()) {
                try {
                    byte[] digest = MessageDigest.getInstance("MD5")
                            .digest(rawPassword.toString().getBytes(StandardCharsets.UTF_8));
                    String md5 = HexFormat.of().formatHex(digest);
                    return MessageDigest.isEqual(md5.getBytes(StandardCharsets.US_ASCII),
                            encodedPassword.getBytes(StandardCharsets.US_ASCII));
                } catch (NoSuchAlgorithmException e) {
                    return false;
                }
            }
            return bcrypt.matches(rawPassword, encodedPassword);
        }

        @Override
        public boolean upgradeEncoding(String encodedPassword) {
            return encodedPassword != null && MD5_HEX.matcher(encodedPassword).matches();
        }
    }
}
