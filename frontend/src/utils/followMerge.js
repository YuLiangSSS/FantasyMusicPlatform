/**
 * 「关注的歌手」与「关注的人」合并展示。
 *
 * <p>两套关系表：{@code cre_singer_follow}（关注歌手）和 {@code t_user_follow}（关注账号）。
 * 音乐人本质是多了歌手身份的平台账号，同一个人会在两边各出现一次——
 * 展示时按人去重：账号那一行打「歌手」标记，歌手分组里不再重复出现，数字也只算一次。</p>
 *
 * @param {Array} artists 关注的歌手（ArtistVO，带 userId，纯曲库歌手为 null）
 * @param {Array} users   关注的人（社交接口返回，带 userId）
 * @returns {{singers: Array, artistByUser: Map<number, object>, count: number}}
 */
export function mergeFollowed(artists = [], users = []) {
  const artistList = Array.isArray(artists) ? artists : []
  const userList = Array.isArray(users) ? users : []

  // userId -> 歌手，用来给「用户」那一行加歌手标记
  const artistByUser = new Map()
  for (const artist of artistList) {
    const uid = Number(artist?.userId)
    if (uid) artistByUser.set(uid, artist)
  }

  const followedUserIds = new Set(userList.map((item) => Number(item?.userId)))
  // 已经被「用户」那一行代表的歌手不再单独列一遍
  const singers = artistList.filter((artist) => {
    const uid = Number(artist?.userId)
    return !uid || !followedUserIds.has(uid)
  })

  return { singers, artistByUser, count: userList.length + singers.length }
}
