package com.labellens.label_lens_backend.products;

import com.labellens.label_lens_backend.common.ApiException;
import com.labellens.label_lens_backend.scan.ProductCategory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ProductController {

    private final ProductDatabaseClient database;

    public ProductController(ProductDatabaseClient database) {
        this.database = database;
    }

    /** Verified product data for a barcode, used to pre-fill or cross-check label text. */
    @GetMapping("/api/products/lookup")
    public VerifiedProduct lookup(@RequestParam String barcode, @RequestParam(defaultValue = "food") String category) {
        if (!barcode.matches("^[0-9]{8,14}$")) {
            throw ApiException.badRequest("INVALID_BARCODE", "Barcode must be 8-14 digits.");
        }
        ProductCategory productCategory = ProductCategory.from(category);
        if (!ProductDatabaseClient.supports(productCategory)) {
            throw ApiException.badRequest("UNSUPPORTED_CATEGORY",
                    "Barcode lookup is available for food, supplements, cosmetics and personal care products.");
        }
        return database.lookupBarcode(barcode, productCategory)
                .orElseThrow(() -> ApiException.notFound("This barcode was not found in "
                        + ProductDatabaseClient.sourceFor(productCategory) + "."));
    }
}
