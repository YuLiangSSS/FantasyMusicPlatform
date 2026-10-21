# -*- coding: utf-8 -*-
"""把 my-redis 中属于幻乐的键迁移到独立的 fantasy-redis（6380）

用法：python scripts/migrate_redis.py [--delete-source]
"""
import sys

import redis

SOURCE = redis.Redis(host="127.0.0.1", port=6379, db=0, decode_responses=False)
TARGET = redis.Redis(host="127.0.0.1", port=6380, db=0, decode_responses=False)
PREFIX = "fantasy:"


def main():
    delete_source = "--delete-source" in sys.argv
    keys = [k for k in SOURCE.scan_iter(match=PREFIX + "*", count=1000)]
    print("待迁移键数量：%d" % len(keys))
    if not keys:
        print("源实例没有幻乐数据，直接跳过")
        return
    migrated = 0
    pipeline = TARGET.pipeline(transaction=False)
    pending = 0
    for key in keys:
        dump = SOURCE.dump(key)
        if dump is None:
            continue
        ttl = SOURCE.ttl(key)
        if ttl is None or ttl < 0:
            ttl = 0
        pipeline.restore(key, ttl, dump, replace=True)
        pending += 1
        if pending >= 200:
            pipeline.execute()
            migrated += pending
            pending = 0
            pipeline = TARGET.pipeline(transaction=False)
    if pending:
        pipeline.execute()
        migrated += pending

    print("已迁移键数量：%d" % migrated)
    print("目标实例 DBSIZE：%d" % TARGET.dbsize())
    sample = sorted(k.decode() for k in TARGET.scan_iter(match=PREFIX + "music:songs", count=10))
    print("校验键：%s" % sample)
    zscore = TARGET.zscore("fantasy:music:rank:play", "1")
    print("校验排行分数（歌曲1播放量）：%s" % zscore)

    if delete_source:
        deleted = 0
        for key in keys:
            deleted += SOURCE.delete(key)
        print("已从源实例删除幻乐键：%d，源实例剩余 DBSIZE：%d" % (deleted, SOURCE.dbsize()))
    else:
        print("源实例保留数据，DBSIZE：%d" % SOURCE.dbsize())


if __name__ == "__main__":
    main()
