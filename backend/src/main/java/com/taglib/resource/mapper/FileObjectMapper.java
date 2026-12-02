package com.taglib.resource.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.taglib.resource.entity.FileObject;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface FileObjectMapper extends BaseMapper<FileObject> {

    /**
     * 查询资源当前最新可用文件对象。
     */
    @Select("SELECT * FROM file_object WHERE resource_id = #{resourceId} AND storage_status = 'AVAILABLE' ORDER BY created_at DESC LIMIT 1")
    FileObject selectLatestAvailableByResourceId(@Param("resourceId") Long resourceId);
}
