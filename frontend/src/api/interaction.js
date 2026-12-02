import request from './request'

/**
 * 互动相关接口（SRS 5.1.0 点赞/差评、5.2.0 收藏、5.3.0 下载，负责人 D）。
 * 同 search.js：函数 resolve 出来的已经是业务数据本身。
 */

/**
 * 点赞 / 差评
 * @param {number} resourceId
 * @param {'LIKE'|'DISLIKE'|'NONE'} rating 再次提交相同值 = 取消（后端也做了同样的兜底）
 * @returns {Promise<{likeCount:number, dislikeCount:number, myRating:string}>}
 */
export function rateResource(resourceId, rating) {
  return request.post(`/resources/${resourceId}/rating`, { rating })
}

/**
 * 收藏 / 取消收藏（幂等）
 * @returns {Promise<{favorited:boolean}>}
 */
export function favoriteResource(resourceId, favorite) {
  return request.post(`/resources/${resourceId}/favorite`, { favorite })
}

/**
 * 下载地址：用 <a href> 让浏览器原生下载，不走 axios。
 * 失败时后端返回 JSON，浏览器会显示成一段文本——可接受的降级，
 * 因为进入详情页前拦截器已经校验过权限。
 */
export function downloadUrl(resourceId) {
  return `/api/resources/${resourceId}/download`
}
