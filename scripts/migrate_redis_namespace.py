# 迁移旧 Redis 键时还要保留过期时间和索引里的引用。脚本默认先预览，实际复制和验证见 migrate。
"""Offline, non-destructive copy of known VideoDesk Redis keys, including TTL and index references.

Dry-run by default. Stop all application writers before --apply --quiesced.
Credentials are read from the environment or an explicitly chosen env file, never logged.
"""
import argparse
import json
import os
import socket
from local_runtime import load_environment

PREFIX = b'videodesk:'
LEGACY_PREFIXES = tuple(value.encode() for value in (
    'auth:session:', 'auth:login-failures:', 'analysis:active:', 'analysis:completed:',
    'analysis:attempts:', 'analysis:context-owner:', 'agent:checkpoint:', 'agent:feedback:',
    'agent:trace:', 'followup:history:', 'upload:chunked:', 'media:md5:',
    'media:list:v4:user:', 'transcription:active:', 'transcription:state:'))

# Atomic copy: no source deletion, no REPLACE, no TTL extension. Two index sets
# contain key names rather than business values; only those members are remapped.
COPY = r'''
local source, target = KEYS[1], KEYS[2]
local payload = redis.call('DUMP', source)
if not payload then return 0 end
local ttl = redis.call('PTTL', source)
if ttl == -2 or ttl == 0 then return 0 end
local indexed = string.sub(source, -6) == ':goals' and
    (string.sub(source,1,17) == 'agent:checkpoint:' or string.sub(source,1,17) == 'agent:trace:task:')
local function mapped(member)
    for i=3,#ARGV do
        if string.sub(member,1,string.len(ARGV[i])) == ARGV[i] then return ARGV[2] .. member end
    end
    return member
end
local members = nil
if indexed then members = redis.call('SMEMBERS', source) end
if redis.call('EXISTS',target) == 1 then
    if members then
        if redis.call('TYPE',target).ok ~= 'set' or redis.call('SCARD',target) ~= #members then return -1 end
        for _,member in ipairs(members) do
            if redis.call('SISMEMBER',target,mapped(member)) ~= 1 then return -1 end
        end
        return 2
    end
    local kind = redis.call('TYPE',source).ok
    if redis.call('TYPE',target).ok ~= kind then return -1 end
    if kind == 'hash' then
        if redis.call('HLEN',source) ~= redis.call('HLEN',target) then return -1 end
        local fields = redis.call('HGETALL',source)
        for i=1,#fields,2 do if redis.call('HGET',target,fields[i]) ~= fields[i+1] then return -1 end end
        return 2
    elseif kind == 'set' then
        if redis.call('SCARD',source) ~= redis.call('SCARD',target) then return -1 end
        for _,member in ipairs(redis.call('SMEMBERS',source)) do
            if redis.call('SISMEMBER',target,member) ~= 1 then return -1 end
        end
        return 2
    elseif kind == 'list' then
        if redis.call('LLEN',source) ~= redis.call('LLEN',target) then return -1 end
        local left,right = redis.call('LRANGE',source,0,-1),redis.call('LRANGE',target,0,-1)
        for i=1,#left do if left[i] ~= right[i] then return -1 end end
        return 2
    end
    if redis.call('DUMP',target) == payload then return 2 end
    return -1
end
if ARGV[1] ~= '1' then return 1 end
redis.call('RESTORE',target,math.max(ttl,0),payload)
if members then
    for _,member in ipairs(members) do
        local newMember = mapped(member)
        if newMember ~= member then
            redis.call('SREM',target,member)
            redis.call('SADD',target,newMember)
        end
    end
    if ttl > 0 then redis.call('PEXPIRE',target,ttl) end
end
return 1
'''


class Redis:
    """Small binary-safe RESP2 client for this maintenance tool; no dependency installation needed."""
    def __init__(self, host, port, password='', database=0, username=''):
        self.socket = socket.create_connection((host, int(port)), timeout=15)
        self.stream = self.socket.makefile('rb')
        try:
            if password:
                self.command('AUTH', *([username, password] if username else [password]))
            self.command('SELECT', int(database))
        except Exception:
            self.close()
            raise

    def command(self, *parts):
        values = [part if isinstance(part, bytes) else str(part).encode() for part in parts]
        self.socket.sendall(b'*'+str(len(values)).encode()+b'\r\n'+b''.join(
            b'$'+str(len(value)).encode()+b'\r\n'+value+b'\r\n' for value in values))
        return self._read()

    def _read(self):
        line = self.stream.readline()
        if not line:
            raise ConnectionError('Redis connection closed')
        kind, value = line[:1], line[1:-2]
        if kind == b'-':
            raise RuntimeError('Redis command failed; inspect server status without exposing credentials')
        if kind == b'+': return value
        if kind == b':': return int(value)
        size = int(value)
        if size == -1: return None
        if kind == b'*': return [self._read() for _ in range(size)]
        if kind == b'$':
            data = self.stream.read(size)
            if len(data) != size or self.stream.read(2) != b'\r\n':
                raise ConnectionError('Incomplete Redis response')
            return data
        raise RuntimeError('Unsupported Redis response')

    def close(self):
        self.stream.close()
        self.socket.close()


# 源键中可能保存其他键的名称。复制时除了值与剩余寿命，也要核对索引指向的新位置。
def migrate(client, apply=False):
    counts = {'copied' if apply else 'wouldCopy': 0, 'alreadyEqual': 0, 'conflicts': 0, 'expired': 0}
    seen = set()
    for prefix in LEGACY_PREFIXES:
        cursor = b'0'
        while True:
            cursor, keys = client.command('SCAN', cursor, 'MATCH', prefix+b'*', 'COUNT', 200)
            for key in keys:
                if key in seen: continue
                seen.add(key)
                result = client.command('EVAL', COPY, 2, key, PREFIX+key,
                                        int(apply), PREFIX, *LEGACY_PREFIXES)
                category = {-1:'conflicts', 0:'expired', 1:'copied' if apply else 'wouldCopy', 2:'alreadyEqual'}[result]
                counts[category] += 1
            if cursor == b'0': break
    return counts


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--env-file', help='Explicit local configuration file, parsed as data')
    parser.add_argument('--apply', action='store_true')
    parser.add_argument('--quiesced', action='store_true', help='All old/new application writers have stopped')
    args = parser.parse_args()
    # 复制过程中若仍有应用写旧键，已核对的数据随时可能变化，所以执行复制前需要确认写入已停止。
    if args.apply and not args.quiesced:
        parser.error('--apply requires --quiesced; stop all application writers first')
    if args.env_file:
        load_environment(args.env_file)
    client = Redis(os.getenv('REDIS_HOST','127.0.0.1'), os.getenv('REDIS_PORT','6379'),
                   os.getenv('REDIS_PASSWORD',''), os.getenv('REDIS_DATABASE','0'), os.getenv('REDIS_USERNAME',''))
    try:
        result = migrate(client, args.apply)
        print(json.dumps(result))
        if result['conflicts']:
            raise SystemExit(2)
    finally:
        client.close()


if __name__ == '__main__':
    main()
