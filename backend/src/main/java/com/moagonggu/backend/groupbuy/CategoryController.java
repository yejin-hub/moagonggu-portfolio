package com.moagonggu.backend.groupbuy;
import org.springframework.web.bind.annotation.*;
import java.util.List;
@RestController
public class CategoryController {
    private final GroupBuyService service;
    public CategoryController(GroupBuyService service){this.service=service;}
    @GetMapping("/api/categories")
    public List<GroupBuyDtos.CategoryResponse> list(){return service.categories();}
}
