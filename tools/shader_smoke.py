#!/usr/bin/env python3
"""Compile selected production GLSL functions and execute numerical fixtures in a
surfaceless Mesa OpenGL context. This does not compile the entire RuneLite
shader permutation matrix or load the game client, cache, or real textures."""
import ctypes as C, os, pathlib, math, re
os.environ['EGL_PLATFORM']='surfaceless'
os.environ['LIBGL_ALWAYS_SOFTWARE']='1'
E=C.CDLL('libEGL.so.1'); G=C.CDLL('libGL.so.1')
I=C.c_int; U=C.c_uint; P=C.c_void_p; F=C.c_float
def fn(lib,name,ret,*args):
    f=getattr(lib,name); f.restype=ret; f.argtypes=args; return f
get=fn(E,'eglGetDisplay',P,P); d=get(None)
init=fn(E,'eglInitialize',U,P,C.POINTER(I),C.POINTER(I))
major=I();minor=I();assert init(d,C.byref(major),C.byref(minor))
assert fn(E,'eglBindAPI',U,U)(0x30A2)
attrs=(I*15)(0x3033,1,0x3040,8,0x3024,8,0x3023,8,0x3022,8,0x3021,8,0x3038,0,0)
cfg=P(); count=I()
assert fn(E,'eglChooseConfig',U,P,C.POINTER(I),C.POINTER(P),I,C.POINTER(I))(d,attrs,C.byref(cfg),1,C.byref(count)) and count.value
ctxattrs=(I*7)(0x3098,3,0x30FB,3,0x30FD,1,0x3038)
ctx=fn(E,'eglCreateContext',P,P,P,P,C.POINTER(I))(d,cfg,None,ctxattrs);assert ctx
sattrs=(I*5)(0x3057,2,0x3056,2,0x3038)
surf=fn(E,'eglCreatePbufferSurface',P,P,P,C.POINTER(I))(d,cfg,sattrs);assert surf
assert fn(E,'eglMakeCurrent',U,P,P,P,P)(d,surf,surf,ctx)
print('Renderer:',fn(G,'glGetString',C.c_char_p,U)(0x1F01).decode())
print('GL version:',fn(G,'glGetString',C.c_char_p,U)(0x1F02).decode())
root=pathlib.Path(__file__).resolve().parents[1] / 'src/main/resources/rs117/hd'
misc=(root/'utils/misc.glsl').read_text(); caustics=(root/'utils/caustics.glsl').read_text()
water=(root/'utils/water.glsl').read_text()
specular=(root/'utils/specular.glsl').read_text()
lights=(root/'utils/lights.glsl').read_text()
light_functions='\n'.join(line for line in lights.splitlines() if not line.startswith(('#include','#pragma')))
def extract(source,name):
    start=re.search(r'(?m)^\s*(?:vec3|float|mat3|void) '+name+r'\(',source).start()
    opening=source.index('{',start); level=1; i=opening+1
    while level:
        level += (source[i]=='{')-(source[i]=='}'); i+=1
    return source[start:i]
helpers='\n'.join([extract(misc,'normalizeOrFallback'),extract(misc,'normalizedLayerWeights'),extract(misc,'cotangent_frame'),extract(caustics,'causticsIncidence'),extract(misc,'terrainSurfaceWeights'),extract(specular,'terrainSpecularVisibility'),extract(water,'compressWaterReflectionNormal'),extract(specular,'specular'),extract(water,'waterCelestialFoamVisibility')])
# Actual statements from water.glsl; only expose local inputs and wrap in a function.
foam=water[water.index('float foamAmount = smoothstep'):water.index('float opacityFresnel =')]
foam_highlight=water[water.index('baseColor += pointLightsSpecularOut * (1.0 - litFoamAmount)'):water.index('// The same bounded alpha')]
alpha=water[water.index('float alpha = clamp(max(baseOpacity'):water.index('if (waterType.isFlat)')]
depth=extract(water,'sampleUnderwater')
actual_caustics=extract(caustics,'sampleCausticsChannelGrad')+'\n'+extract(caustics,'sampleCausticsGrad')
# Compile the full depth function with narrowly scoped fixture uniforms and a constant nonzero caustic sample.
frag='#version 330 core\n'+helpers+'''
struct WaterType { vec3 depthColor; float hasFoam; };
struct Global { bool underwaterCaustics; vec3 underwaterCausticsColor; float underwaterCausticsStrength; float lightStrength; int pointLightsCount; };
uniform Global uboGlobal;
struct PointLight { vec4 position; vec4 color; };
struct LightBlock { PointLight PointLightArray[1]; };
uniform LightBlock uboLights;
#define DYNAMIC_LIGHTS 1
#define TILED_LIGHTING 0
'''+light_functions+'''
vec2 worldUvs(float x){return vec2(x);}
float animationFrame(float x){return x;}
// A synthetic mip chain is used for actual textureGrad execution. The
// underwater fixture uses a constant colored return to isolate absorption.
uniform sampler2DArray textureArray;
struct MaterialFixture { int colorMap; };
const MaterialFixture MAT_CAUSTICS_MAP=MaterialFixture(0);
#define sampleCausticsGrad actualSampleCausticsGrad
'''+actual_caustics+'''
#undef sampleCausticsGrad
vec3 sampleCausticsGrad(vec2 a,vec2 b,float c,vec2 dx,vec2 dy,float scale){return vec3(.2,.4,.6);}
'''+depth+'''
float foamFixture(float mask,float enabled,float gradient) {
    float shoreLineMask = mask + (gl_FragCoord.x - .5) * gradient;
    WaterType waterType; waterType.hasFoam = enabled;
'''+foam+'''
    return foamAmount;
}
vec3 foamHighlight(float litFoamAmount,vec3 pointLightsSpecularOut,vec3 directionalSpecular) {
    vec3 baseColor = vec3(0);
    vec3 specularComposite = mix(directionalSpecular, vec3(0.0), litFoamAmount);
'''+foam_highlight+'''
    return baseColor;
}
float boundedAlpha(float baseOpacity,float litFoamAmount,float opacityFresnel,vec3 specularComposite) {
'''+alpha+'''
return alpha;
}
uniform int mode;
uniform vec3 a,b,c;
out vec4 result;
void main(){
 if(mode==0) result=vec4(normalizedLayerWeights(a,b),1);
 else if(mode==1) result=vec4(normalizeOrFallback(a,b),1);
 else if(mode==2) result=vec4(causticsIncidence(a.x),0,0,1);
 else if(mode==3) result=vec4(compressWaterReflectionNormal(a,b),1);
 else if(mode==4) result=vec4(boundedAlpha(a.x,a.y,a.z,b),0,0,1);
 else if(mode==5 || mode==6) {vec3 color=vec3(1); WaterType w; w.depthColor=b; sampleUnderwater(color,w,a.x,a.y,a.z,vec2(.01,0),vec2(0,.01)); result=vec4(color,1);}
 else if(mode==7) result=vec4(terrainSurfaceWeights(a,b,c.x),1);
 else if(mode==8) result=vec4(terrainSpecularVisibility(a.x),0,0,1);
 else if(mode==9) result=vec4(foamFixture(a.x,a.y,a.z),0,0,1);
 else if(mode==10) result=vec4(foamHighlight(a.x,b,c),1);
 else if(mode==11) result=vec4(actualSampleCausticsGrad(vec2(.25),vec2(.75),.005,vec2(a.x,0),vec2(0,a.x),a.y),1);
 else if(mode==12) result=vec4(specular(vec3(.15,.25,.6),vec3(1,0,0),vec3(a.x,0,0),b,c),0,0,1);
 else if(mode==14) result=vec4(waterCelestialFoamVisibility(a.x,a.y>0.0),0,0,1);
 else if(mode>=15) {
    vec3 diff=vec3(0),shine=vec3(0);
    calculateLighting(vec3(0), c, b, vec3(1,0,0), vec3(30), vec3(1), 0.0,
        mode==15 || mode==17, diff, shine);
    result=vec4(mode==15 || mode==16 ? shine : diff,1);
 }
 else {float f=sampleCausticsChannelGrad(vec2(.25),vec2(.75),vec2(a.x,0),vec2(0,a.x),a.y);result=vec4(f,0,0,1);}

}
'''
vert='#version 330 core\nvoid main(){const vec2 p[3]=vec2[3](vec2(-1,-1),vec2(3,-1),vec2(-1,3));gl_Position=vec4(p[gl_VertexID],0,1);}'
create=fn(G,'glCreateShader',U,U); source=fn(G,'glShaderSource',None,U,I,C.POINTER(C.c_char_p),C.POINTER(I)); compile_=fn(G,'glCompileShader',None,U)
getiv=fn(G,'glGetShaderiv',None,U,U,C.POINTER(I)); getlog=fn(G,'glGetShaderInfoLog',None,U,I,C.POINTER(I),P)
def compile_shader(text,kind):
    sh=create(kind); src=C.c_char_p(text.encode());source(sh,1,C.byref(src),None);compile_(sh);ok=I();getiv(sh,0x8B81,C.byref(ok))
    if not ok.value:
        buf=C.create_string_buffer(8192);getlog(sh,len(buf),None,buf);raise AssertionError(buf.value.decode())
    return sh
vs=compile_shader(vert,0x8B31); fs=compile_shader(frag,0x8B30)
pr=fn(G,'glCreateProgram',U)(); attach=fn(G,'glAttachShader',None,U,U);attach(pr,vs);attach(pr,fs)
fn(G,'glLinkProgram',None,U)(pr);ok=I();fn(G,'glGetProgramiv',None,U,U,C.POINTER(I))(pr,0x8B82,C.byref(ok)); assert ok.value
fn(G,'glUseProgram',None,U)(pr)
vao=U();fn(G,'glGenVertexArrays',None,I,C.POINTER(U))(1,C.byref(vao));fn(G,'glBindVertexArray',None,U)(vao)
tex=U();fn(G,'glGenTextures',None,I,C.POINTER(U))(1,C.byref(tex));fn(G,'glBindTexture',None,U,U)(0x0DE1,tex)
fn(G,'glTexImage2D',None,U,I,I,I,I,I,U,U,P)(0x0DE1,0,0x8814,2,2,0,0x1908,0x1406,None)
fbo=U();fn(G,'glGenFramebuffers',None,I,C.POINTER(U))(1,C.byref(fbo));fn(G,'glBindFramebuffer',None,U,U)(0x8D40,fbo)
fn(G,'glFramebufferTexture2D',None,U,U,U,U,I)(0x8D40,0x8CE0,0x0DE1,tex,0)
assert fn(G,'glCheckFramebufferStatus',U,U)(0x8D40)==0x8CD5
fn(G,'glViewport',None,I,I,I,I)(0,0,2,2)
# RGBA32F array with distinct constant red values at each mip. This makes
# incorrect derivative scaling observable without copyrighted textures.
arraytex=U();fn(G,'glGenTextures',None,I,C.POINTER(U))(1,C.byref(arraytex))
fn(G,'glBindTexture',None,U,U)(0x8C1A,arraytex)
param=fn(G,'glTexParameteri',None,U,U,I)
param(0x8C1A,0x2801,0x2700);param(0x8C1A,0x2800,0x2600);param(0x8C1A,0x813D,3)
image3d=fn(G,'glTexImage3D',None,U,I,I,I,I,I,I,U,U,P)
for level,col in enumerate((.2,.4,.6,.8)):
    size=8>>level
    pix=(F*(size*size*4))(*([col,0,0,1]*(size*size)))
    image3d(0x8C1A,level,0x8814,size,size,1,0,0x1908,0x1406,pix)

loc=fn(G,'glGetUniformLocation',I,U,C.c_char_p)
mode=loc(pr,b'mode');a=loc(pr,b'a');b=loc(pr,b'b');c=loc(pr,b'c')
ui=fn(G,'glUniform1i',None,I,I); uf=fn(G,'glUniform3f',None,I,F,F,F)
draw=fn(G,'glDrawArrays',None,U,I,I); read=fn(G,'glReadPixels',None,I,I,I,I,U,U,P)
u1=fn(G,'glUniform1f',None,I,F)
u4=fn(G,'glUniform4f',None,I,F,F,F,F)
ui(loc(pr,b'uboGlobal.pointLightsCount'),1)
u4(loc(pr,b'uboLights.PointLightArray[0].color'),.8,.6,.4,1)
ui(loc(pr,b'uboGlobal.underwaterCaustics'),0)
ui(loc(pr,b'textureArray'),0)
uf(loc(pr,b'uboGlobal.underwaterCausticsColor'),1,.5,.25)
u1(loc(pr,b'uboGlobal.underwaterCausticsStrength'),.8)
u1(loc(pr,b'uboGlobal.lightStrength'),1.5)
get_error=fn(G,'glGetError',U)
def evaluate(m,x,y,z=(0,0,0)):
    ui(mode,m);uf(a,*x);uf(b,*y);uf(c,*z)
    if m>=15: u4(loc(pr,b'uboLights.PointLightArray[0].position'),*x,100)
    ui(loc(pr,b'uboGlobal.underwaterCaustics'),int(m==6))
    draw(4,0,3)
    out=(F*4)();read(0,0,1,1,0x1908,0x1406,out);assert get_error()==0;return list(out)[:3]
def near(res,expected,tol=3e-5):
    assert all(math.isfinite(x) and abs(x-y)<tol for x,y in zip(res,expected)),(res,expected)
def ss(l,h,v):
    t=max(0,min(1,(v-l)/(h-l)));return t*t*(3-2*t)
n=0
for x,y,expected in [((1,0,0),(0,1,1),(0,.5,.5)),((.2,.2,.6),(0,1,1),(0,.25,.75)),((.9,-.01,.11),(0,1,1),(0,0,1)),((0,0,0),(1,1,1),(1/3,1/3,1/3))]:
    near(evaluate(0,x,y),expected);n+=1
for x,y,expected in [((0,0,0),(0,-1,0),(0,-1,0)),((3,-4,0),(0,-1,0),(.6,-.8,0))]:
    near(evaluate(1,x,y),expected);n+=1
for v in [-2,-.1,0,.02,.185,.35,.5,1,2]:
    i=max(0,min(1,v));near(evaluate(2,(v,0,0),(0,0,0)),(i*ss(.02,.35,i),0,0));n+=1
for e in [1e-9,1e-6,1e-4,.01,.25,.8,1]:
    vx=math.sqrt(1-e*e)
    for x in [-1,-.25,0,.25,1]:
        for z in [-1,0,1]:
            v=(vx,-e,0);r=evaluate(3,(x,-.16,z),v)
            assert all(math.isfinite(c) for c in r)
            near((sum(c*c for c in r),0,0),(1,0,0))
            assert e+2*sum(c*d for c,d in zip(r,v))*r[1] <= 1e-5,(e,x,z,r)
            n+=1
for v in [0,.3,1,10,1000]:
    near(evaluate(4,(.4,.2,.6),(v,0,0)),(max(.6,min(1,v/3)),0,0));n+=1
for d_ in [-10,0,75,150,325,500,800]:
    tint=(.1,.5,.8)
    if d_<150:
        t=ss(0,150,max(d_,0));a_=t+.25*t*(1-t);expected=[1-(1-x)*a_ for x in tint]
    else:
        expected=[x*(1-ss(150,500,d_)) for x in tint]
    near(evaluate(5,(d_,0,0),tint),expected);n+=1
# Shadow-aware caustics: fixture texture nonzero, real production depth function.
for depth_value in [0,75,150,325,500,800]:
    tint=(.1,.5,.8)
    base=evaluate(5,(depth_value,1,1),tint)
    for incidence in [-.5,0,.1,.35,1]:
        inc=max(0,min(1,incidence));angular=inc*ss(.02,.35,inc)
        last=base
        for shadow_visibility in [-.1,0,.25,.75,1,1.5]:
            factor=(1-ss(0,512,depth_value))*angular*max(0,min(1,shadow_visibility))*1.5*.8
            expected=[v*(1+t*color*factor) for v,t,color in zip(base,(.2,.4,.6),(1,.5,.25))]
            actual=evaluate(6,(depth_value,incidence,shadow_visibility),tint)
            near(actual,expected)
            assert all(v>=l-3e-5 for v,l in zip(actual,last))
            last=actual;n+=1
# Visible layer weights at edges, endpoints and interior transitions.
for x,y in [((1,0,0),(0,.25,.75)),((.2,.8,0),(0,0,1)),((0,1,0),(1,0,0))]:
    for blend in [-1,0,.1,.25,.5,.75,1,2]:
        f=max(0,min(1,blend))
        result=evaluate(7,x,y,(blend,0,0))
        near(result,tuple((1-f)*u+f*v for u,v in zip(x,y)))
        near((sum(result),0,0),(1,0,0));n+=1
for incidence in [-1,0,.001,.01,.05,.075,.1,.15,.5,1,2]:
    near(evaluate(8,(incidence,0,0),(0,0,0)),(ss(0,.15,max(0,min(1,incidence))),0,0));n+=1
# Run the actual derivative/cubic shoreline sequence over a 2x2 fragment quad.
shape=lambda x:ss(0,.8,max(0,min(.8,x)))*.8
for mask in [0,.1,.25,.3,.33,.35,.4,.5,.8,1]:
    for gradient in [0,.01,.05,.2]:
        for has_foam in [0,1]:
            f=shape(mask);width=max(1e-4,min(.05,abs(shape(mask+gradient)-f)))
            curve=max(0,1-(1-f)/.7)
            expected=min(1,curve**3)*has_foam*ss(0,width,f-.3)
            near(evaluate(9,(mask,has_foam,gradient),(0,0,0)),(expected,0,0));n+=1
for coverage in [0,.25,.5,.75,1]:
    points=(.2,.4,.6);sun=(.3,.6,.9)
    near(evaluate(10,(coverage,0,0),points,sun),tuple((p+d/3)*(1-coverage) for p,d in zip(points,sun)));n+=1
# Explicit gradients: verify sampled mip levels for both flow gradients.
# min selects the lower red sample; reverse the chain in separate cases to
# expose the second layer's footprint as well.
for reverse in [False, True]:
    colors=(.8,.6,.4,.2) if reverse else (.2,.4,.6,.8)
    for level,col in enumerate(colors):
        size=8>>level
        pix=(F*(size*size*4))(*([col,0,0,1]*(size*size)))
        image3d(0x8C1A,level,0x8814,size,size,1,0,0x1908,0x1406,pix)
    for footprint in [.02,.125,.25,.5,1]:
        for scale2 in [.5,1,2]:
            mip=lambda f:max(0,min(3,math.floor(math.log2(f*8)+.5)))
            expected=min(colors[mip(footprint)],colors[mip(footprint*scale2)])
            near(evaluate(11,(footprint,scale2,0),(0,0,0)),(expected,)*3);n+=1
            near(evaluate(13,(footprint,scale2,0),(0,0,0)),(expected,0,0));n+=1
# Shared exponent fast path and the independent-lobe fallback.
for gloss in [(0,0,0),(30,30,30),(100,100,100),(500,500,500),(1,30,100)]:
    for angle in [-1,0,.01,.25,.5,.9,.99,1,2]:
        for strengths in [(0,0,0),(.2,.75,1.4)]:
            d=max(1e-10,min(1,angle))
            expected=sum(d**g*s*w for g,s,w in zip(gloss,strengths,(.15,.25,.6)))
            near(evaluate(12,(angle,0,0),gloss,strengths),(expected,0,0));n+=1
for coverage in [-1,0,.01,.25,.5,.75,1,2]:
    for hazard in [False,True]:
        expected=1 if hazard else 1-.35*max(0,min(1,coverage))
        near(evaluate(14,(coverage,int(hazard),0),(0,0,0)),(expected,0,0));n+=1
# Execute the complete production non-tiled point-light function. View
# direction is aligned to the reflected ray to expose the backside highlight.
for incidence in [-1,-.5,0,.05,.075,.15,.5,1]:
    light=(math.sqrt(max(0,1-incidence*incidence)),incidence,0)
    normal=(0,1,0)
    view=(-light[0],light[1],0)
    attenuation=(1-.1)**2
    for m in [15,16,17,18]:
        factor=attenuation*(ss(0,.15,max(0,incidence)) if m==15 else 1)
        if m in [17,18]: factor=attenuation*max(0,incidence)
        near(evaluate(m,light,view,normal),tuple(factor*x for x in (.8,.6,.4)));n+=1
print('Compiled GLSL 330 helper/fixture shaders; software-rendered cases passed:',n)
