package com.mio.libpatcher.transformer;

import com.mio.libpatcher.util.LogUtil;
import javassist.CtClass;
import javassist.CtMethod;
import java.util.Arrays;
import java.util.List;

public class ShaderFixTransformer implements BaseTransformer {
    private static final List<String> TARGETS = Arrays.asList(
        "net.minecraft.client.renderer.RenderPipelines",
        "net.minecraft.client.renderer.CloudRenderer",
        "com.mojang.blaze3d.platform.NativeLibrariesBootstrap",
        "org.lwjgl.system.MemoryUtil",
        "com.sun.jna.Native",
        "com.mojang.renderpearl.backend.opengl.GlBackend",
        "com.mojang.renderpearl.backend.opengl.GlPipelineRecompiler",
        "com.mojang.renderpearl.api.device.DeviceLimits",
        "com.mojang.renderpearl.backend.opengl.GlStateManager",
        "com.mojang.renderpearl.frontend.shaders.PipelineValidator"
    );

    @Override
    public String getTargetClassName() {
        return "";
    }

    @Override
    public List<String> getTargetClassNames() {
        return TARGETS;
    }

    @Override
    public void transform(CtClass ctClass) throws Throwable {
        String name = ctClass.getName();
        LogUtil.info("ShaderFixTransformer: Transforming " + name);

        boolean useFlatClouds = "1".equals(System.getenv("BLADE_USE_FLAT_CLOUDS"));

        if (name.equals("net.minecraft.client.renderer.RenderPipelines")) {
            if (useFlatClouds) {
                for (CtMethod method : ctClass.getDeclaredMethods("getStaticPipelines")) {
                    method.setBody("{\n" +
                        "    java.util.List list = new java.util.ArrayList();\n" +
                        "    java.util.Iterator it = PIPELINES_BY_LOCATION.values().iterator();\n" +
                        "    while (it.hasNext()) {\n" +
                        "        Object p = it.next();\n" +
                        "        if (p != null && !p.toString().endsWith(\"/clouds\") && (!p.toString().contains(\"clouds\") || p.toString().contains(\"flat_clouds\"))) {\n" +
                        "            list.add(p);\n" +
                        "        }\n" +
                        "    }\n" +
                        "    return list;\n" +
                        "}");
                    LogUtil.info("ShaderFixTransformer: Retaining pipelines for flat cloud fallback");
                }
            } else {
                LogUtil.info("ShaderFixTransformer: Running native volumetric clouds on desktop Vulkan Zink");
            }
        } else if (name.equals("net.minecraft.client.renderer.CloudRenderer")) {
            if (useFlatClouds) {
                for (CtMethod method : ctClass.getDeclaredMethods("render")) {
                    if (method.getParameterTypes().length >= 1) {
                        method.insertBefore("{\n" +
                            "    if ($1 != null && $1.toString().equals(\"FANCY\")) {\n" +
                            "        $1 = net.minecraft.client.CloudStatus.FAST;\n" +
                            "    }\n" +
                            "}");
                        LogUtil.info("ShaderFixTransformer: Routed CloudRenderer to FAST flat clouds under GL4ES");
                    }
                }
            } else {
                LogUtil.info("ShaderFixTransformer: Running native volumetric clouds on desktop Vulkan Zink");
            }
        } else if (name.equals("com.mojang.blaze3d.platform.NativeLibrariesBootstrap")) {
            for (CtMethod method : ctClass.getDeclaredMethods("tryLoadingVulkan")) {
                method.setBody("{ return false; }");
                LogUtil.info("ShaderFixTransformer: Patched NativeLibrariesBootstrap.tryLoadingVulkan to return false");
            }
            for (CtMethod method : ctClass.getDeclaredMethods("loadSdl")) {
                method.setBody("{\n" +
                    "    try {\n" +
                    "        java.lang.Class.forName(\"org.lwjgl.sdl.SDLMain\").getMethod(\"SDL_SetMainReady\", new java.lang.Class[0]).invoke(null, new java.lang.Object[0]);\n" +
                    "        System.out.println(\"[ShaderFixTransformer] Called SDL_SetMainReady successfully\");\n" +
                    "    } catch (Throwable t) {\n" +
                    "        System.err.println(\"[ShaderFixTransformer] loadSdl warning: \" + t);\n" +
                    "    }\n" +
                    "}");
                LogUtil.info("ShaderFixTransformer: Patched NativeLibrariesBootstrap.loadSdl to call SDL_SetMainReady");
            }
        } else if (name.equals("org.lwjgl.system.MemoryUtil")) {
            for (CtMethod method : ctClass.getDeclaredMethods("getCacheLineSize")) {
                method.setBody("{ return 64; }");
                LogUtil.info("ShaderFixTransformer: Patched MemoryUtil.getCacheLineSize to return 64");
            }
        } else if (name.equals("com.sun.jna.Native")) {
            for (CtMethod method : ctClass.getDeclaredMethods("loadNativeDispatchLibrary")) {
                method.setBody("{\n" +
                    "    String bootPath = System.getProperty(\"jna.boot.library.path\");\n" +
                    "    if (bootPath != null) {\n" +
                    "        String path = bootPath + \"/libjnidispatch.so\";\n" +
                    "        try {\n" +
                    "            System.load(path);\n" +
                    "            jnidispatchPath = path;\n" +
                    "            System.out.println(\"[ShaderFixTransformer] Loaded jnidispatch from \" + path);\n" +
                    "            return;\n" +
                    "        } catch (Throwable t) {\n" +
                    "            System.err.println(\"[ShaderFixTransformer] System.load jnidispatch error: \" + t);\n" +
                    "        }\n" +
                    "    }\n" +
                    "    try {\n" +
                    "        System.loadLibrary(\"jnidispatch\");\n" +
                    "        System.out.println(\"[ShaderFixTransformer] Loaded jnidispatch via System.loadLibrary\");\n" +
                    "        return;\n" +
                    "    } catch (Throwable t) {\n" +
                    "        System.err.println(\"[ShaderFixTransformer] System.loadLibrary jnidispatch error: \" + t);\n" +
                    "    }\n" +
                    "}");
                LogUtil.info("ShaderFixTransformer: Patched com.sun.jna.Native.loadNativeDispatchLibrary");
            }
            for (CtMethod method : ctClass.getDeclaredMethods("isCompatibleVersion")) {
                method.setBody("{ return true; }");
                LogUtil.info("ShaderFixTransformer: Patched com.sun.jna.Native.isCompatibleVersion to return true");
            }
        } else if (name.equals("com.mojang.renderpearl.backend.opengl.GlBackend")) {
            for (CtMethod method : ctClass.getDeclaredMethods("loadLibrary")) {
                method.setBody("{\n" +
                    "    if (this.libraryLoaded) return;\n" +
                    "    try {\n" +
                    "        org.lwjgl.system.FunctionProvider fp = org.lwjgl.opengl.GL.getFunctionProvider();\n" +
                    "        if (fp instanceof org.lwjgl.system.SharedLibrary) {\n" +
                    "            org.lwjgl.sdl.SDLVideo.SDL_GL_LoadLibrary(((org.lwjgl.system.SharedLibrary) fp).getPath());\n" +
                    "        }\n" +
                    "    } catch (Throwable t) {}\n" +
                    "    this.libraryLoaded = true;\n" +
                    "}");
                LogUtil.info("ShaderFixTransformer: Patched GlBackend.loadLibrary to bypass glGetError mismatch");
            }
        } else if (name.equals("com.mojang.renderpearl.backend.opengl.GlPipelineRecompiler")) {
            String oitUnrollSnippet =
                "    if ($3 != null && ($3.indexOf(\"_frag_output_\") >= 0 || $3.indexOf(\"coeff[\") >= 0)) {\n" +
                "        java.util.regex.Matcher declM = java.util.regex.Pattern.compile(\"out\\\\s+vec4\\\\s+(_frag_output_\\\\d+|coeff)\\\\s*\\\\[\\\\s*(\\\\d+)\\\\s*\\\\]\").matcher($3);\n" +
                "        if (declM.find()) {\n" +
                "            String arrName = declM.group(1);\n" +
                "            int attachCount = Integer.parseInt(declM.group(2));\n" +
                "            String src = $3;\n" +
                "            java.util.regex.Pattern outerP = java.util.regex.Pattern.compile(\n" +
                "                \"for\\\\s*\\\\(\\\\s*int\\\\s+(\\\\w+)\\\\s*=\\\\s*0\\\\s*;\\\\s*\\\\1\\\\s*<\\\\s*\" + attachCount + \"\\\\s*;\\\\s*(?:\\\\1\\\\+\\\\+|\\\\+\\\\+\\\\1|\\\\1\\\\s*\\\\+=\\\\s*1)\\\\s*\\\\)\\\\s*\\\\{\");\n" +
                "            java.util.regex.Matcher outerM = outerP.matcher(src);\n" +
                "            while (outerM.find()) {\n" +
                "                String outerVar = outerM.group(1);\n" +
                "                int bodyStart = outerM.end();\n" +
                "                int depth = 1;\n" +
                "                int pos = bodyStart;\n" +
                "                while (pos < src.length() && depth > 0) {\n" +
                "                    char ch = src.charAt(pos);\n" +
                "                    if (ch == '{') depth++;\n" +
                "                    else if (ch == '}') depth--;\n" +
                "                    pos++;\n" +
                "                }\n" +
                "                if (depth == 0) {\n" +
                "                    String body = src.substring(bodyStart, pos - 1);\n" +
                "                    if (body.indexOf(arrName + \"[\") >= 0) {\n" +
                "                        java.util.regex.Pattern innerP = java.util.regex.Pattern.compile(\n" +
                "                            \"for\\\\s*\\\\(\\\\s*int\\\\s+(\\\\w+)\\\\s*=\\\\s*0\\\\s*;\\\\s*\\\\1\\\\s*<\\\\s*4\\\\s*;\\\\s*(?:\\\\1\\\\+\\\\+|\\\\+\\\\+\\\\1|\\\\1\\\\s*\\\\+=\\\\s*1)\\\\s*\\\\)\\\\s*\\\\{([^{}]*)\\\\}\");\n" +
                "                        java.util.regex.Matcher innerM = innerP.matcher(body);\n" +
                "                        String bodyUnrolledInner = body;\n" +
                "                        if (innerM.find()) {\n" +
                "                            String innerVar = innerM.group(1);\n" +
                "                            String innerStmt = innerM.group(2);\n" +
                "                            StringBuilder ib = new StringBuilder();\n" +
                "                            for (int jj = 0; jj < 4; jj++) {\n" +
                "                                ib.append(\"    \").append(innerStmt.replaceAll(\"\\\\b\" + innerVar + \"\\\\b\", String.valueOf(jj))).append(\"\\n\");\n" +
                "                            }\n" +
                "                            bodyUnrolledInner = body.substring(0, innerM.start()) + ib.toString() + body.substring(innerM.end());\n" +
                "                        }\n" +
                "                        StringBuilder sb = new StringBuilder();\n" +
                "                        for (int aa = 0; aa < attachCount; aa++) {\n" +
                "                            sb.append(\"{\\n\").append(bodyUnrolledInner.replaceAll(\"\\\\b\" + outerVar + \"\\\\b\", String.valueOf(aa))).append(\"\\n}\\n\");\n" +
                "                        }\n" +
                "                        $3 = src.substring(0, outerM.start()) + sb.toString() + src.substring(pos);\n" +
                "                        break;\n" +
                "                    }\n" +
                "                }\n" +
                "            }\n" +
                "        }\n" +
                "    }\n";
            String constArrayUnrollSnippet =
                "    if ($3 != null && $3.indexOf(\"[](\") >= 0) {\n" +
                "        java.util.regex.Pattern _caP = java.util.regex.Pattern.compile(\"(?:const\\\\s+)?(vec[234]|float|int)(?:\\\\s+(\\\\w+)\\\\s*\\\\[\\\\s*(\\\\d+)\\\\s*\\\\]|\\\\s*\\\\[\\\\s*(\\\\d+)\\\\s*\\\\]\\\\s+(\\\\w+))\\\\s*=\\\\s*\\\\1\\\\s*\\\\[\\\\s*\\\\d*\\\\s*\\\\]\\\\s*\\\\(([^;]+)\\\\)\\\\s*;\");\n" +
                "        String _csrc = $3;\n" +
                "        StringBuilder _helpers = new StringBuilder();\n" +
                "        int _arrIdx = 0;\n" +
                "        while (true) {\n" +
                "            java.util.regex.Matcher _caM = _caP.matcher(_csrc);\n" +
                "            if (!_caM.find()) break;\n" +
                "            String _type = _caM.group(1);\n" +
                "            String _arrName = _caM.group(2) != null ? _caM.group(2) : _caM.group(5);\n" +
                "            String _init = _caM.group(6);\n" +
                "            java.util.List _elems = new java.util.ArrayList();\n" +
                "            int _pd = 0; int _st = 0;\n" +
                "            for (int _k = 0; _k < _init.length(); _k++) {\n" +
                "                char _ch = _init.charAt(_k);\n" +
                "                if (_ch == '(') _pd++;\n" +
                "                else if (_ch == ')') _pd--;\n" +
                "                else if (_ch == ',' && _pd == 0) {\n" +
                "                    _elems.add(_init.substring(_st, _k).trim());\n" +
                "                    _st = _k + 1;\n" +
                "                }\n" +
                "            }\n" +
                "            String _last = _init.substring(_st).trim();\n" +
                "            if (_last.length() > 0) _elems.add(_last);\n" +
                "            if (_elems.size() == 0) break;\n" +
                "            String _fn = \"_rp_arr_\" + (_arrIdx++);\n" +
                "            _helpers.append(_type).append(\" \").append(_fn).append(\"(int _i) {\\n\");\n" +
                "            for (int _ei = 0; _ei < _elems.size() - 1; _ei++) {\n" +
                "                _helpers.append(_ei == 0 ? \"    if (_i <= 0) return \" : \"    if (_i == \" + _ei + \") return \");\n" +
                "                _helpers.append((String) _elems.get(_ei)).append(\";\\n\");\n" +
                "            }\n" +
                "            _helpers.append(\"    return \").append((String) _elems.get(_elems.size() - 1)).append(\";\\n}\\n\");\n" +
                "            _csrc = _csrc.substring(0, _caM.start()) + _csrc.substring(_caM.end());\n" +
                "            java.util.regex.Pattern _useP = java.util.regex.Pattern.compile(\"\\\\b\" + java.util.regex.Pattern.quote(_arrName) + \"\\\\s*\\\\[\");\n" +
                "            while (true) {\n" +
                "                java.util.regex.Matcher _useM = _useP.matcher(_csrc);\n" +
                "                if (!_useM.find()) break;\n" +
                "                int _bd = 1; int _bp = _useM.end();\n" +
                "                while (_bp < _csrc.length() && _bd > 0) {\n" +
                "                    char _bch = _csrc.charAt(_bp);\n" +
                "                    if (_bch == '[') _bd++;\n" +
                "                    else if (_bch == ']') _bd--;\n" +
                "                    _bp++;\n" +
                "                }\n" +
                "                if (_bd != 0) break;\n" +
                "                String _idxExpr = _csrc.substring(_useM.end(), _bp - 1);\n" +
                "                _csrc = _csrc.substring(0, _useM.start()) + _fn + \"(\" + _idxExpr + \")\" + _csrc.substring(_bp);\n" +
                "            }\n" +
                "        }\n" +
                "        if (_helpers.length() > 0) {\n" +
                "            java.util.regex.Matcher _fnM = java.util.regex.Pattern.compile(\"\\\\n\\\\s*(?:void|vec[234]|mat[234]|float|int|bool)\\\\s+\\\\w+\\\\s*\\\\(\").matcher(_csrc);\n" +
                "            if (_fnM.find()) {\n" +
                "                $3 = _csrc.substring(0, _fnM.start() + 1) + _helpers.toString() + _csrc.substring(_fnM.start() + 1);\n" +
                "            }\n" +
                "        }\n" +
                "    }\n";
            for (CtMethod method : ctClass.getDeclaredMethods("compileShader")) {
                if (useFlatClouds) {
                    method.insertBefore("{\n" +
                        "    if ($3 != null && ($3.contains(\"CloudFaces\") || $3.contains(\"isamplerBuffer\"))) {\n" +
                        "        $3 = \"#version 330\\n#extension GL_ARB_separate_shader_objects : enable\\nout float _interface_variable_00;\\nout vec4 _interface_variable_01;\\nout float vertexDistance;\\nout vec4 vertexColor;\\nvoid main() { gl_Position = vec4(0.0, 0.0, -100.0, 1.0); _interface_variable_00 = 0.0; _interface_variable_01 = vec4(0.0); vertexDistance = 0.0; vertexColor = vec4(0.0); }\\n\";\n" +
                        "    }\n" +
                        oitUnrollSnippet +
                        constArrayUnrollSnippet +
                        "}");
                    LogUtil.info("ShaderFixTransformer: Patched GlPipelineRecompiler.compileShader (flat clouds + unrolled OIT & const arrays)");
                } else {
                    method.insertBefore("{\n" +
                        oitUnrollSnippet +
                        "}");
                    LogUtil.info("ShaderFixTransformer: Patched GlPipelineRecompiler.compileShader with unrolled OIT transmittance (Vulkan Zink)");
                }
                method.insertAfter(
                    "if ($_ == com.mojang.renderpearl.backend.opengl.GlShaderModule.INVALID_SHADER && $3 != null) {\n" +
                    "    System.out.println(\"[MioLibPatcher/DEBUG] Failed shader \" + $1 + \" (\" + $2 + \"):\\n\" + $3);\n" +
                    "}"
                );
            }
        } else if (name.equals("com.mojang.renderpearl.api.device.DeviceLimits")) {
            for (CtMethod method : ctClass.getDeclaredMethods("minUniformOffsetAlignment")) {
                method.insertAfter(
                    "if ($_ < 256) {\n" +
                    "    $_ = 256;\n" +
                    "}"
                );
            }
            LogUtil.info("ShaderFixTransformer: Patched DeviceLimits.minUniformOffsetAlignment to >= 256");
        } else if (name.equals("com.mojang.renderpearl.backend.opengl.GlStateManager")) {
            for (CtMethod method : ctClass.getDeclaredMethods("_colorMask")) {
                if (method.getParameterTypes().length == 2) {
                    method.setBody(
                        "{\n" +
                        "    com.mojang.blaze3d.systems.RenderSystem.assertOnRenderThread();\n" +
                        "    if ($2 != COLOR_MASK[$1]) {\n" +
                        "        COLOR_MASK[$1] = $2;\n" +
                        "        if ($1 == 0) {\n" +
                        "            org.lwjgl.opengl.GL33C.glColorMask(($2 & 1) != 0, ($2 & 2) != 0, ($2 & 4) != 0, ($2 & 8) != 0);\n" +
                        "        }\n" +
                        "    }\n" +
                        "}"
                    );
                }
            }
            for (CtMethod method : ctClass.getDeclaredMethods("_enableBlend")) {
                if (method.getParameterTypes().length == 1) {
                    method.setBody(
                        "{\n" +
                        "    com.mojang.blaze3d.systems.RenderSystem.assertOnRenderThread();\n" +
                        "    if (!BLEND_ENABLE[$1]) {\n" +
                        "        BLEND_ENABLE[$1] = true;\n" +
                        "        if ($1 == 0) org.lwjgl.opengl.GL33C.glEnable(3042);\n" +
                        "    }\n" +
                        "}"
                    );
                }
            }
            for (CtMethod method : ctClass.getDeclaredMethods("_disableBlend")) {
                if (method.getParameterTypes().length == 1) {
                    method.setBody(
                        "{\n" +
                        "    com.mojang.blaze3d.systems.RenderSystem.assertOnRenderThread();\n" +
                        "    if (BLEND_ENABLE[$1]) {\n" +
                        "        BLEND_ENABLE[$1] = false;\n" +
                        "        if ($1 == 0) org.lwjgl.opengl.GL33C.glDisable(3042);\n" +
                        "    }\n" +
                        "}"
                    );
                }
            }
            LogUtil.info("ShaderFixTransformer: Patched GlStateManager indexed colorMask/blend to non-indexed GL33C");
        } else if (name.equals("com.mojang.renderpearl.frontend.shaders.PipelineValidator")) {
            for (CtMethod method : ctClass.getDeclaredMethods("validateSPIRV")) {
                String retType = method.getReturnType().getName();
                if ("boolean".equals(retType)) {
                    method.setBody("{ return true; }");
                } else if ("void".equals(retType)) {
                    method.setBody("{ return; }");
                } else {
                    method.setBody("{ return null; }");
                }
                LogUtil.info("ShaderFixTransformer: Patched PipelineValidator.validateSPIRV (" + retType + ") to skip missing spvSoftwareVersionString");
            }
        }
    }
}
