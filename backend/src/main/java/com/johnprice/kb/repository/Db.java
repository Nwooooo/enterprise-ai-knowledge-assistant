package com.johnprice.kb.repository;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.function.*;
/** insert-or-update helper so services read like save(). */
public class Db {
  public static <T> T save(BaseMapper<T> m,T e,Supplier<Long> id){
    if(id.get()==null)m.insert(e);else m.updateById(e);return e;}
}
