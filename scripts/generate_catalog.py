# -*- coding: utf-8 -*-
"""幻乐 Fantasy Music 曲库种子数据生成器

生成 backend/fantasy-music-service/src/main/resources/data/catalog.json
所有歌曲/歌手/专辑均为原创虚构数据，歌词由本项目原创撰写，不含任何版权素材。
"""
import json
import os
from pypinyin import lazy_pinyin

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(BASE, "backend", "fantasy-music-service", "src", "main", "resources", "data", "catalog.json")

GENRE_TAGS = {
    "电子": ["电子", "氛围", "夜晚"],
    "流行": ["流行", "治愈", "华语"],
    "民谣": ["民谣", "木吉他", "故事"],
    "古风": ["古风", "国风", "江湖"],
    "摇滚": ["摇滚", "热血", "现场"],
    "R&B": ["R&B", "温柔", "夜晚"],
    "说唱": ["说唱", "节奏", "城市"],
    "轻音乐": ["纯音乐", "放松", "氛围"],
}

# ------------------------------------------------------------------ 歌词素材（原创）
POOLS = {
    "电子": [
        "霓虹在血管里流淌",
        "我把心跳调成节拍",
        "穿过数据构成的海洋",
        "星尘落在你的肩头",
        "一整夜的低频呼吸",
        "城市醒来之前别停",
        "让光年缩短成一秒",
        "我们在脉冲里相拥",
        "电流写下的那封情书",
        "闪烁成银河的形状",
        "别关掉这束微光",
        "它通往你在的地方",
        "宇宙在耳机里展开",
        "我等你按下播放键",
        "夜色是我们的舞台",
        "节拍把时间拉得很长",
    ],
    "流行": [
        "晚风把心事吹成波浪",
        "你的名字在耳边发烫",
        "我数着路灯等你回望",
        "街角的风铃轻轻响",
        "想说的话绕了几条街",
        "藏进一句晚安里面",
        "如果心动有声音",
        "大概就是这个夏天",
        "你笑的样子像晴天",
        "把乌云都照亮一点",
        "我练习了很久的告白",
        "在你转身时忘了语言",
        "星光落在你的睫毛",
        "时间忽然变得很慢",
        "就让我陪你走一段",
        "从黄昏走到天亮",
    ],
    "民谣": [
        "旧巷的月光爬过窗台",
        "木吉他还剩三根弦在响",
        "火车开过春天的田野",
        "我带走了整个村庄的风",
        "母亲在门口缝着旧衣裳",
        "炊烟把黄昏写得温柔",
        "那些没说出口的远方",
        "都长成了夜里的小路",
        "山野的来信写了很久",
        "字里行间都是麦田",
        "我把青春押给了一场雨",
        "醒来时已是另一个秋天",
        "如果有一天我回到这里",
        "请留一盏灯给我",
        "风把思念吹散又聚拢",
        "像候鸟记得回家的方向",
    ],
    "古风": [
        "一壶清酒敬山河",
        "半盏灯火照归人",
        "青石巷口听雨落",
        "白衣沾了旧时尘",
        "长风过境吹散雪",
        "谁在城头等一人",
        "折一枝梅换一封信",
        "墨痕未干人已远",
        "月照长安三千里",
        "梦里故人尚未还",
        "我以青岚换青衫",
        "换不来你回眸一看",
        "琴弦断在第三声",
        "江山如画你如风",
        "若此生只能见一面",
        "愿是江南烟雨时",
    ],
    "摇滚": [
        "把音量开到最大",
        "让世界听见我说话",
        "逆着风我也要奔跑",
        "就算鞋底磨成飞沙",
        "他们说这条路太长",
        "我说长才配叫远方",
        "燃尽所有的夜晚",
        "换一次不后悔的狂",
        "别问我为什么坚持",
        "心跳就是我的答案",
        "荒野里也有信号",
        "只要我还站得起来",
        "把眼泪酿成一杯酒",
        "敬那些没被记住的梦",
        "天亮之前别叫醒我",
        "我还在路上",
    ],
    "R&B": [
        "深夜电台放着旧歌",
        "你的气息在房间游走",
        "我慢半拍地靠近你",
        "怕惊动这暧昧的节奏",
        "灯光很懒 夜很慢",
        "你的笑是唯一的答案",
        "微醺里说了真心话",
        "醒来又假装不在意",
        "你的名字是首情诗",
        "我读了很多遍还脸红",
        "慢一点 再慢一点",
        "让这个晚上长一点",
        "心跳踩着鼓点走",
        "我们谁都不先说出口",
        "如果爱有颜色",
        "大概是你眼里的琥珀",
    ],
    "说唱": [
        "城市的夜 灯比星亮",
        "我把心事写进指纹",
        "每一步都踩在节奏上",
        "别问我终点在哪个路口",
        "雾里看花 也看得清自己",
        "街角的 flow 是我的呼吸",
        "从零点零一分开始",
        "把所有质疑变成 verse",
        "快递我寄给未来",
        "签收人写着我的名字",
        "没人看好 那就更好",
        "我把嘲笑写进副歌",
        "银河列车不停站",
        "我在下一节车厢等你",
        "节拍落下的那一秒",
        "世界安静得刚好",
    ],
    "轻音乐": [
        "（纯音乐，请闭眼聆听）",
    ],
}

# ------------------------------------------------------------------ 专辑与歌曲
ARTISTS = [
    {
        "id": 1, "name": "星野川", "genre": "电子", "region": "上海",
        "followers": 862000,
        "bio": "用合成器描摹星轨与夜航的独立音乐人，擅长把宇宙的辽阔写进流行旋律里。",
        "albums": [
            {"id": 1, "title": "星海旅人", "date": "2026-09-18",
             "desc": "一张写给夜航者的电子专辑，合成器像星尘一样铺满整片夜空。",
             "songs": [("星海旅人", 986000), ("流光纪元", 542000), ("极夜回声", 318000), ("银河渡口", 276000)]},
            {"id": 15, "title": "光年之外", "date": "2026-10-15",
             "desc": "把思念调成低频，寄往光年之外。",
             "songs": [("光年之外的信", 401000), ("星尘漫游", 188000), ("黑洞边缘", 233000), ("引力波", 167000)]},
        ],
    },
    {
        "id": 2, "name": "苏晚晴", "genre": "流行", "region": "杭州",
        "followers": 1240000,
        "bio": "声音像晚风一样柔软，擅长用最简单的一句话，唱出最心动的那一秒。",
        "albums": [
            {"id": 2, "title": "晚风告白", "date": "2026-08-22",
             "desc": "关于夏天、心动和没说出口的告白。",
             "songs": [("晚风告白", 872000), ("想见你时", 613000), ("云层之上", 355000), ("落日飞车", 289000)]},
            {"id": 16, "title": "拂晓", "date": "2026-10-20",
             "desc": "在黎明之前，把星星摘给你。",
             "songs": [("拂晓", 154000), ("晴天以南", 268000), ("把星星摘给你", 396000), ("深夜想你", 312000)]},
        ],
    },
    {
        "id": 3, "name": "陆行舟", "genre": "民谣", "region": "成都",
        "followers": 436000,
        "bio": "背着吉他走过很多小城，把路上遇见的风、麦田和旧巷写成歌。",
        "albums": [
            {"id": 3, "title": "旧巷月光", "date": "2025-11-07",
             "desc": "写给回不去的故乡，和一直亮着的那盏灯。",
             "songs": [("旧巷月光", 521000), ("山野来信", 302000), ("火车经过春天", 263000), ("风把思念吹散", 198000)]},
        ],
    },
    {
        "id": 4, "name": "阿岚", "genre": "古风", "region": "西安",
        "followers": 693000,
        "bio": "以琵琶与合成器交错的国风唱作人，唱江湖，也唱长安的雪。",
        "albums": [
            {"id": 4, "title": "青岚谣", "date": "2026-03-14",
             "desc": "一曲青岚，半生山河。",
             "songs": [("青岚谣", 512000), ("长安雪", 388000), ("折枝", 241000), ("山河入梦", 205000)]},
        ],
    },
    {
        "id": 5, "name": "陈默", "genre": "R&B", "region": "广州",
        "followers": 578000,
        "bio": "深夜电台的常驻声音，用慵懒的转音讲成年人的心事。",
        "albums": [
            {"id": 5, "title": "深夜电台", "date": "2026-06-30",
             "desc": "凌晨两点的频道，只播给睡不着的人。",
             "songs": [("深夜电台", 604000), ("慢半拍", 337000), ("你的名字是诗", 452000), ("微醺", 286000)]},
        ],
    },
    {
        "id": 6, "name": "林一", "genre": "摇滚", "region": "北京",
        "followers": 761000,
        "bio": "舞台上的火，台下的沉默少年。相信音量可以解决大部分问题。",
        "albums": [
            {"id": 6, "title": "逆光奔跑", "date": "2025-09-12",
             "desc": "把不甘心写成和弦，然后开到最大声。",
             "songs": [("逆光奔跑", 731000), ("荒野信号", 342000), ("燃尽之夜", 289000), ("少年不言败", 415000)]},
        ],
    },
    {
        "id": 7, "name": "Neon Pulse", "genre": "电子", "region": "深圳",
        "followers": 829000,
        "bio": "赛博霓虹下的电子双人组，节拍是他们与世界对话的方式。",
        "albums": [
            {"id": 7, "title": "Neon Rain", "date": "2026-07-19",
             "desc": "Neon Rain 落下的时候，整座城市都在跳舞。",
             "songs": [("Neon Rain", 658000), ("Midnight Drive", 421000), ("Afterglow", 267000), ("Cyber Bloom", 199000)]},
        ],
    },
    {
        "id": 8, "name": "夏之遥", "genre": "流行", "region": "厦门",
        "followers": 918000,
        "bio": "海边长大的夏日系歌手，一开口就是汽水、沙滩和十七岁。",
        "albums": [
            {"id": 8, "title": "夏日汽水", "date": "2026-05-20",
             "desc": "冰镇过的旋律，适合在傍晚打开。",
             "songs": [("夏日汽水", 587000), ("心动预告", 402000), ("沙滩与风筝", 268000), ("橘子海", 331000)]},
        ],
    },
    {
        "id": 9, "name": "白桃汽水", "genre": "电子", "region": "重庆",
        "followers": 482000,
        "bio": "甜味电子组合，把少女心和合成器一起摇晃到冒泡。",
        "albums": [
            {"id": 9, "title": "白桃气泡", "date": "2026-04-11",
             "desc": "开盖会有声音的专辑。",
             "songs": [("白桃气泡", 446000), ("城市漫游", 288000), ("失重星球", 352000), ("霓虹甜心", 640000)]},
        ],
    },
    {
        "id": 10, "name": "远山乐队", "genre": "摇滚", "region": "昆明",
        "followers": 512000,
        "bio": "从山谷里走出来的四人乐队，吉他是他们的语言。",
        "albums": [
            {"id": 10, "title": "远山呼唤", "date": "2025-12-25",
             "desc": "山的那边，有我们没唱完的歌。",
             "songs": [("远山呼唤", 468000), ("无人区", 255000), ("铁轨与星", 213000), ("野草", 337000)]},
        ],
    },
    {
        "id": 11, "name": "顾清歌", "genre": "古风", "region": "苏州",
        "followers": 654000,
        "bio": "吴侬软语里的古风女声，唱遍江南烟雨与千里江山。",
        "albums": [
            {"id": 11, "title": "清歌引", "date": "2026-02-08",
             "desc": "一曲清歌，引你入梦。",
             "songs": [("清歌引", 475000), ("江上清风", 301000), ("月落长安", 389000), ("一梦千年", 226000)]},
        ],
    },
    {
        "id": 12, "name": "鹿屿", "genre": "民谣", "region": "大连",
        "followers": 389000,
        "bio": "住在海边小岛的民谣歌手，歌里有潮汐、木屋和慢船。",
        "albums": [
            {"id": 12, "title": "岛屿日记", "date": "2026-01-16",
             "desc": "一本用吉他写成的岛屿日记。",
             "songs": [("岛屿日记", 356000), ("潮汐", 212000), ("木屋与海", 184000), ("慢船去远方", 247000)]},
        ],
    },
    {
        "id": 13, "name": "江月白", "genre": "说唱", "region": "武汉",
        "followers": 573000,
        "bio": "把城市夜行写成韵脚的说唱新人，flow 里有一股不服气的劲。",
        "albums": [
            {"id": 13, "title": "雾里看花", "date": "2026-10-02",
             "desc": "雾散之前，先把话说完。",
             "songs": [("雾里看花", 433000), ("街角flow", 278000), ("城市夜行", 316000), ("零点零一分", 254000)]},
        ],
    },
    {
        "id": 14, "name": "Kira", "genre": "说唱", "region": "长沙",
        "followers": 445000,
        "bio": "星际快递员兼说唱歌手，把每一句 verse 打包寄往未来。",
        "albums": [
            {"id": 14, "title": "星际快递", "date": "2026-09-02",
             "desc": "寄件人：Kira，收件人：未来的你。",
             "songs": [("星际快递", 371000), ("银河列车", 292000), ("量子心跳", 218000), ("赛博月光", 265000)]},
        ],
    },
]

INSTRUMENTAL = {"星尘漫游", "拂晓", "潮汐"}

BANNERS = [1, 65, 9, 33]
HOT_KEYWORDS = ["星海", "晚风", "古风", "逆光", "Neon", "深夜", "星际", "本地珍藏"]

LOCAL_JSON = os.path.join(BASE, "scripts", "local_tracks.json")
LOCAL_PLAY_COUNTS = [468000, 392000, 337000, 285000, 254000]
LOCAL_DATES = ["2025-11-08", "2025-09-21", "2025-08-14", "2025-07-30", "2025-06-18"]


def py(text):
    parts = lazy_pinyin(text)
    return "".join(parts)


def initials(text):
    parts = lazy_pinyin(text)
    return "".join(p[0] for p in parts if p)


def make_lyric(title, artist, genre, index, instrumental):
    if instrumental:
        return ""
    pool = POOLS[genre]
    start = (index * 5) % len(pool)
    lines = [pool[(start + i) % len(pool)] for i in range(14)]
    # 避免相邻重复
    for i in range(1, len(lines)):
        if lines[i] == lines[i - 1]:
            lines[i] = pool[(start + i + 3) % len(pool)]
    out = [
        "[00:00.00]%s" % title,
        "[00:02.50]演唱：%s" % artist,
        "[00:05.00]作词：幻乐创作组",
        "[00:07.00]作曲：幻乐创作组",
        "[00:12.00] ",
    ]
    t = 14.0
    for i, line in enumerate(lines):
        if i == 7:
            out.append("[%02d:%05.2f] " % (int((t - 1) // 60), (t - 1) % 60))
        out.append("[%02d:%05.2f]%s" % (int(t // 60), t % 60, line))
        t += 6.2
    return "\n".join(out)


def build():
    artists, albums, songs, lyrics = [], [], [], {}
    album_by_id = {}
    song_id = 0
    for a in ARTISTS:
        song_titles = []
        album_count = 0
        for al in a["albums"]:
            album_count += 1
            album_by_id[al["id"]] = al
            song_titles.extend([s[0] for s in al["songs"]])
        artists.append({
            "id": a["id"],
            "name": a["name"],
            "avatarUrl": "/avatars/a%02d.svg" % a["id"],
            "coverUrl": "/covers/c%02d.svg" % a["albums"][0]["id"],
            "bio": a["bio"],
            "genre": a["genre"],
            "region": a["region"],
            "songCount": len(song_titles),
            "albumCount": album_count,
            "followerCount": a["followers"],
            "pinyin": py(a["name"]),
            "initials": initials(a["name"]),
        })

    for a in ARTISTS:
        for al in a["albums"]:
            albums.append({
                "id": al["id"],
                "title": al["title"],
                "artistId": a["id"],
                "artistName": a["name"],
                "coverUrl": "/covers/c%02d.svg" % al["id"],
                "releaseDate": al["date"],
                "description": al["desc"],
                "songCount": len(al["songs"]),
                "pinyin": py(al["title"]),
            })

    for a in ARTISTS:
        for al in a["albums"]:
            for track_no, (title, play) in enumerate(al["songs"], start=1):
                song_id += 1
                genre = a["genre"]
                instrumental = title in INSTRUMENTAL
                tags = list(GENRE_TAGS.get(genre, []))
                if title in ("星海旅人", "银河渡口", "光年之外的信", "星尘漫游", "黑洞边缘", "引力波", "银河列车"):
                    tags.append("星空")
                songs.append({
                    "id": song_id,
                    "title": title,
                    "subtitle": al["title"],
                    "artistId": a["id"],
                    "artistName": a["name"],
                    "albumId": al["id"],
                    "albumName": al["title"],
                    "coverUrl": "/covers/c%02d.svg" % al["id"],
                    "audioUrl": "/audio/preview-%d.mp3" % ((song_id - 1) % 8 + 1),
                    "duration": 100,
                    "genre": "轻音乐" if instrumental else genre,
                    "tags": tags,
                    "releaseDate": al["date"],
                    "playCount": play,
                    "favoriteCount": int(play * 0.06),
                    "trackNo": track_no,
                    "pinyin": py(title),
                    "initials": initials(title),
                    "hasLyric": not instrumental,
                })
                lyrics[str(song_id)] = make_lyric(title, a["name"], genre, song_id, instrumental)

    catalog = {
        "artists": artists,
        "albums": albums,
        "songs": songs,
        "lyrics": lyrics,
        "banners": BANNERS,
        "hotKeywords": HOT_KEYWORDS,
    }
    merge_local_tracks(catalog)
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8") as f:
        json.dump(catalog, f, ensure_ascii=False, indent=2)
    print("artists=%d albums=%d songs=%d lyrics=%d" % (
        len(catalog["artists"]), len(catalog["albums"]), len(catalog["songs"]),
        len([v for v in catalog["lyrics"].values() if v])))
    ids = {b for b in catalog["banners"]}
    assert ids.issubset({s["id"] for s in catalog["songs"]}), "banner id 不存在"
    print("输出：", OUT)


def merge_local_tracks(catalog):
    """合并用户本地真实音频（G:\\Music&Video）作为「本地珍藏」内容"""
    if not os.path.exists(LOCAL_JSON):
        print("未找到 local_tracks.json，跳过本地音频合并")
        return
    with open(LOCAL_JSON, encoding="utf-8") as f:
        tracks = json.load(f)

    artist_id = max(a["id"] for a in catalog["artists"]) + 1
    album_id = max(a["id"] for a in catalog["albums"]) + 1
    song_id = max(s["id"] for s in catalog["songs"]) + 1

    for index, track in enumerate(tracks):
        aid = artist_id + index
        alid = album_id + index
        cover = "/covers/c%02d.svg" % alid
        avatar = "/avatars/a%02d.svg" % aid
        release_date = LOCAL_DATES[index % len(LOCAL_DATES)]
        artist = {
            "id": aid,
            "name": track["artist"],
            "avatarUrl": avatar,
            "coverUrl": cover,
            "bio": "「本地珍藏」收录的真实音频音乐人，来自幻乐音乐库的私藏收藏。",
            "genre": track["genre"],
            "region": "本地珍藏",
            "songCount": 1,
            "albumCount": 1,
            "followerCount": 68000 + index * 21000,
            "pinyin": py(track["artist"]),
            "initials": initials(track["artist"]),
        }
        album = {
            "id": alid,
            "title": track["album"],
            "artistId": aid,
            "artistName": track["artist"],
            "coverUrl": cover,
            "releaseDate": release_date,
            "description": "来自「本地珍藏」的真实音频单曲，支持完整播放。",
            "songCount": 1,
            "pinyin": py(track["album"]),
        }
        song = {
            "id": song_id + index,
            "title": track["title"],
            "subtitle": track["album"],
            "artistId": aid,
            "artistName": track["artist"],
            "albumId": alid,
            "albumName": track["album"],
            "coverUrl": cover,
            "audioUrl": track["file"],
            "duration": track["duration"],
            "genre": track["genre"],
            "tags": track["tags"],
            "releaseDate": release_date,
            "playCount": LOCAL_PLAY_COUNTS[index % len(LOCAL_PLAY_COUNTS)],
            "favoriteCount": int(LOCAL_PLAY_COUNTS[index % len(LOCAL_PLAY_COUNTS)] * 0.08),
            "trackNo": 1,
            "pinyin": py(track["title"]),
            "initials": initials(track["title"]),
            "hasLyric": False,
            "localTrack": True,
        }
        catalog["artists"].append(artist)
        catalog["albums"].append(album)
        catalog["songs"].append(song)
    print("合并本地珍藏音频 %d 首" % len(tracks))


if __name__ == "__main__":
    build()
