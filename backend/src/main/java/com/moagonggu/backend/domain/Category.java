package com.moagonggu.backend.domain;
import jakarta.persistence.*;
@Entity
@Table(name="categories")
public class Category {
    @Id @Column(length=80) private String id;
    @Column(nullable=false,length=100) private String name;
    @Column(length=80) private String parentId;
    private int sortOrder;
    protected Category() {}
    public Category(String id,String name,String parentId,int sortOrder) {this.id=id;this.name=name;this.parentId=parentId;this.sortOrder=sortOrder;}
    public String getId(){return id;}
    public String getName(){return name;}
    public String getParentId(){return parentId;}
    public int getSortOrder(){return sortOrder;}
}
