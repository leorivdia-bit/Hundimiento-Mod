import gzip,sys,re,collections
own=collections.Counter();top=collections.Counter();n=0
for ev in gzip.open(sys.argv[1],'rt',errors='replace').read().split('jdk.ExecutionSample {')[1:]:
    f=[l.strip() for l in ev.split('\n') if 'line:' in l]
    names=[x.split('(')[0] for x in f]
    if not any('Moulding.apply' in x for x in names): continue
    n+=1; top[names[0]]+=1
    for x in set(names): own[x]+=1
print('PERFIL muestras en Moulding.apply',n)
for k,v in own.most_common(60): print('PERFIL dentro',v,k)
for k,v in top.most_common(25): print('PERFIL punta',v,k)
