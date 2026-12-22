package com.cg.cgaicodemother.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cg.cgaicodemother.entity.App;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 应用表 Mapper
 */
public interface AppMapper extends BaseMapper<App> {

    /**
     * 逻辑删除应用：置 isDelete=1，并把 deployKey 置空以释放唯一键（否则删除后该 key 无法复用）
     *
     * @param id 应用 id
     * @return 受影响行数
     */
    @Update("UPDATE app SET isDelete = 1, deployKey = NULL WHERE id = #{id} AND isDelete = 0")
    int logicDeleteById(@Param("id") Long id);

    /**
     * 原子占用部署状态：仅非 DEPLOYING 且未删除的应用可进入 DEPLOYING（防并发重复发起部署）
     *
     * @param id 应用 id
     * @return 受影响行数（0 表示已在部署中或应用不可用）
     */
    @Update("UPDATE app SET deployStatus = 'DEPLOYING' WHERE id = #{id} AND deployStatus <> 'DEPLOYING' AND isDelete = 0")
    int markDeploying(@Param("id") Long id);
}
