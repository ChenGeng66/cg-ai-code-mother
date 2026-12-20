package com.cg.cgaicodemother.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cg.cgaicodemother.entity.User;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 用户表 Mapper
 */
public interface UserMapper extends BaseMapper<User> {

    /**
     * 逻辑删除用户，并把账号改写为「原名#del{id}」以释放原账号名
     *
     * @param id 用户 id
     * @return 受影响行数
     */
    @Update("UPDATE user SET isDelete = 1, userAccount = CONCAT(userAccount, '#del', id) WHERE id = #{id} AND isDelete = 0")
    int logicDeleteById(@Param("id") Long id);
}
