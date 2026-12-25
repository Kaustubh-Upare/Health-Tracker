import re, collections
parts=collections.defaultdict(set)
for f in ['isa_element_parts.txt','partof_element_parts.txt']:
    for l in open(f,encoding='utf-8').read().splitlines()[1:]:
        c,n,e=l.split('\t'); parts[n.lower()].add(e)
index={}
for l in open('index.tsv').read().splitlines():
    n,off,cs,us=l.split('\t'); index[n.split('/')[-1][:-4]]=(int(off),int(cs),int(us),n)
# name (without the side) -> the app's muscle key; '-' is drawn but never lit
want = {
 'clavicular part of {s} pectoralis major':'chest','sternocostal part of {s} pectoralis major':'chest','abdominal part of {s} pectoralis major':'chest',
 'clavicular part of {s} deltoid':'fdelt','acromial part of {s} deltoid':'sdelt','spinal part of {s} deltoid':'rdelt',
 'descending part of {s} trapezius':'traps','transverse part of {s} trapezius':'traps','ascending part of {s} trapezius':'traps',
 '{s} teres major':'lats','{s} infraspinatus muscle':'-','{s} teres minor':'-','{s} rhomboid major':'traps','{s} serratus anterior':'-',
 '{s} sternocleidomastoid':'-',
 'long head of {s} biceps brachii':'biceps','short head of {s} biceps brachii':'biceps','{s} brachialis':'-','{s} coracobrachialis':'-',
 'long head of {s} triceps brachii':'triceps','lateral head of {s} triceps brachii':'triceps','medial head of {s} triceps brachii':'triceps',
 '{s} brachioradialis':'forearm','{s} flexor carpi radialis':'forearm','{s} palmaris longus':'forearm','humeral head of {s} flexor carpi ulnaris':'forearm','ulnar head of {s} flexor carpi ulnaris':'forearm',
 'humeral head of {s} pronator teres':'forearm','{s} flexor digitorum superficialis':'forearm','{s} extensor carpi radialis longus':'forearm',
 '{s} extensor carpi radialis brevis':'forearm','{s} extensor digitorum':'forearm','{s} extensor carpi ulnaris':'forearm','{s} anconeus':'forearm',
 '{s} abductor pollicis longus':'forearm','{s} extensor digiti minimi':'forearm',
 '{s} external oblique':'obliques',
 '{s} iliocostalis lumborum':'lowback','{s} longissimus thoracis':'lowback',
 '{s} gluteus maximus':'glutes','{s} gluteus medius':'glutes','{s} tensor fasciae latae':'-',
 '{s} rectus femoris':'quads','{s} vastus lateralis':'quads','{s} vastus medialis':'quads','{s} sartorius':'-','{s} adductor longus':'-',
 '{s} gracilis':'-','{s} adductor magnus':'-','{s} pectineus':'-',
 'long head of {s} biceps femoris':'hams','{s} semitendinosus':'hams','{s} semimembranosus':'hams',
 'medial head of {s} gastrocnemius':'calves','lateral head of {s} gastrocnemius':'calves','{s} soleus':'calves',
 '{s} tibialis anterior':'-','{s} fibularis longus':'-','{s} extensor digitorum longus':'-',
 '{s} humerus':'bone','{s} radius':'bone','{s} femur':'bone','{s} tibia':'bone','{s} patella':'bone',
 '{s} clavicle':'bone',
}
chosen={}; missing=[]
for pat,key in want.items():
    for s in ['right','left']:
        n=pat.format(s=s)
        if n in parts: chosen[n]=(key,sorted(e for e in parts[n] if e in index))
        else: missing.append(n)
for n in ['skin','sternum','linea alba']:
    if n in parts: chosen[n]=('skin' if n=='skin' else 'bone',sorted(e for e in parts[n] if e in index))
