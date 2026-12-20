import collections,re,sys
rows=[l.rstrip('\n').split('\t') for l in open(sys.argv[1])]
stat=collections.defaultdict(collections.Counter)
for r in rows:
  lab,chosen,found,detail,won,ok=r
  kind=lab.split(':')[-1]
  okl=re.findall(r'[A-Z_]+',ok.split(':',1)[1])
  res='correct' if chosen in okl else ('other_ok:'+'/'.join(okl) if okl else 'none')
  stat[(kind,chosen)][res]+=1
  stat[('ALL',chosen)][res if not res.startswith('other') else 'other_ok']+=1
for k in sorted(stat): print(k, dict(stat[k]))
