package com.ujjaval.ecommerce.selleraccountservice.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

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
    private Integer accountType;
}
