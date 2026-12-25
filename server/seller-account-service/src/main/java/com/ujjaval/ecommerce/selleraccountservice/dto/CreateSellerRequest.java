package com.ujjaval.ecommerce.selleraccountservice.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CreateSellerRequest {

    @NotBlank
    @Size(max = 150)
    private String companyName;

    @Min(0)
    @Max(1)
    private int accountType;
}
