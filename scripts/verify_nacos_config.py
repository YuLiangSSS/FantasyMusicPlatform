# -*- coding: utf-8 -*-
"""验证 Nacos 配置中心：初始配置拉取 + 服务发现"""
import json
import sys
import urllib.parse
import urllib.request

sys.stdout.reconfigure(encoding="utf-8")
NACOS = "http://127.0.0.1:8848"


def meta():
    with urllib.request.urlopen("http://127.0.0.1:8080/api/meta/config", timeout=10) as resp:
        return json.loads(resp.read().decode("utf-8"))["data"]


def services():
    url = NACOS + "/nacos/v1/ns/catalog/services?pageNo=1&pageSize=20&namespaceId=public"
    with urllib.request.urlopen(url, timeout=10) as resp:
        data = json.loads(resp.read().decode("utf-8"))
    return [item["name"] for item in data.get("serviceList", [])]


def config_list():
    url = NACOS + "/nacos/v1/cs/configs?search=accurate&pageNo=1&pageSize=20&dataId=&group=&tenant="
    with urllib.request.urlopen(url, timeout=10) as resp:
        data = json.loads(resp.read().decode("utf-8"))
    return [(item["dataId"], item["group"]) for item in data.get("pageItems", [])]


info = meta()
print("网关应用名：", info["appName"])
print("平台名称（来自 Nacos fantasy-common.yaml）：", info["platformName"])
print("运营横幅（来自 Nacos 配置中心）：", info["banner"])
print("JWT 有效期（来自 Nacos）：", info["jwtExpireHours"], "小时")
print("Nacos 地址：", info["nacosConfigServer"], "/", info["nacosDiscoveryServer"])

print("\nNacos 已注册服务：", ", ".join(sorted(services())))
print("Nacos 配置列表：", ", ".join("%s(%s)" % (d, g) for d, g in config_list()))
