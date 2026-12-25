package com.ujjaval.ecommerce.paymentservice.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Size;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ShippingAddress {

    @NotBlank
    @Size(max = 100)
    private String firstName;

    @NotBlank
    @Size(max = 100)
    private String lastName;

    @NotBlank
    @Email
    @Size(max = 254)
    private String email;

    @NotBlank
    @Size(max = 200)
    private String addressLine1;

    @Size(max = 200)
    private String addressLine2;

    @NotBlank
    @Size(max = 100)
    private String city;

    @NotBlank
    @Pattern(regexp = "^[A-Z]{2}$", message = "must be a two-letter state code")
    private String stateCode;

    @NotBlank
    @Pattern(regexp = "^\\d{5}(-\\d{4})?$", message = "must be a valid ZIP code")
    private String zipCode;

    @NotBlank
    @Pattern(regexp = "^\\(?\\d{3}\\)?-?\\d{3}-?\\d{4}$", message = "must be a valid phone number")
    private String phoneNumber;
}
