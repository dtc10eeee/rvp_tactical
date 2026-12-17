from convert import *
import subprocess as sub
here=D/'fim92'
dep=Path.home()/'.gradle/caches/modules-2/files-2.1'
cp=[next((Path.home()/'.gradle/caches/forge_gradle/deobf_dependencies/com/github/mcmodderanchor/simplebedrockmodel').glob('2.6.0-*_mapped*/*.jar')),*dep.glob('com.maydaymemory*/**/mae-1.1.2.jar')]
print(cp,flush=True)
cp+=(D.parents[2]/'ywzj_rvp/build/classpath/runClient_minecraftClasspath.txt').read_text().splitlines()
(here/'cp.args').write_text('-cp "'+';'.join(Path(x).as_posix() for x in cp)+';."',encoding='utf8')
p=here/'Verify.java';p.write_text(p.read_text(encoding='utf-8-sig'),encoding='utf8')
for app,args in [('javac',['-proc:none','--release','17','Verify.java']),('java',['Verify',str(A)])]:
 sub.run([f'C:/Program Files/Java/jdk-21.0.11/bin/{app}.exe','@cp.args',*args],check=True,cwd=here)

