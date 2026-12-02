import request from './request'

/**
 * 检索相关接口（SRS 4.1.0～4.4.0，负责人 D）。
 *
 * 约定：request.js 的响应拦截已经解包成 Result.data 并直接返回，
 * 所以这里的函数 resolve 出来的就是业务数据本身，不再是 { code, message, data } 外壳。
 */

/**
 * 检索公开资源
 * @param {Object} params
 * @param {number[]} params.tagIds   选中的标签 id（后端按 AND 语义取交集）
 * @param {string}   params.keyword  关键词，匹配标题与描述
 * @param {string}   params.sortBy   UPLOAD_TIME | DOWNLOAD_COUNT
 * @param {number}   params.page     从 1 开始
 * @param {number}   params.pageSize 10 | 20 | 50
 * @returns {Promise<{total:number, page:number, pageSize:number, list:Array}>}
 */
export function searchResources(params = {}) {
  return request.get('/search', {
    params: {
      // Spring 的 @RequestParam List<Long> 支持逗号分隔；空数组时传 undefined 让该参数不出现
      tag_ids: params.tagIds && params.tagIds.length ? params.tagIds.join(',') : undefined,
      keyword: params.keyword || undefined,
      sort_by: params.sortBy || undefined,
      page: params.page || undefined,
      page_size: params.pageSize || undefined
    }
  })
}

/** 资源详情（含标签、文件信息、我的评价与收藏状态） */
export function getResourceDetail(resourceId) {
  return request.get(`/resources/${resourceId}`)
}
