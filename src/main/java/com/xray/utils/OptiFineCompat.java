package com.xray.utils;

import java.lang.reflect.Field;

/**
 * Reflection-only bridge to OptiFine's shader pipeline, so we don't need OptiFine at compile time.
 *
 * When a shader pack is active OptiFine fires RenderWorldLastEvent while its gbuffer programs and
 * framebuffers are still bound, and the final composite pass then overwrites whatever we drew.
 * {@link #isShaderPackActive()} lets the renderer move its drawing to after the composite instead.
 */
public class OptiFineCompat
{
    // Newer OptiFine (1.12.2 HD_U_E+) first, then the old shadersmod package
    private static final String[] SHADERS_CLASSES = { "net.optifine.shaders.Shaders", "shadersmod.client.Shaders" };

    private static final Field SHADER_PACK_LOADED;
    private static final Field IS_SHADOW_PASS;

    static
    {
        Field loaded = null;
        Field shadow = null;
        for( String name : SHADERS_CLASSES )
        {
            try {
                Class<?> shaders = Class.forName( name, false, OptiFineCompat.class.getClassLoader() );
                loaded = shaders.getField( "shaderPackLoaded" );
                shadow = shaders.getField( "isShadowPass" );
                break;
            }
            catch( ReflectiveOperationException | LinkageError ignored ) {
                loaded = null;
                shadow = null;
            }
        }

        SHADER_PACK_LOADED = loaded;
        IS_SHADOW_PASS = shadow;
    }

    public static boolean isOptiFineShadersPresent()
    {
        return SHADER_PACK_LOADED != null;
    }

    /**
     * @return true if OptiFine is installed and a shader pack is currently in use
     */
    public static boolean isShaderPackActive()
    {
        return getBoolean( SHADER_PACK_LOADED );
    }

    /**
     * @return true while OptiFine is rendering the shadow map (nothing of ours should be drawn there)
     */
    public static boolean isShadowPass()
    {
        return getBoolean( IS_SHADOW_PASS );
    }

    private static boolean getBoolean( Field field )
    {
        if( field == null )
            return false;

        try {
            return field.getBoolean( null );
        }
        catch( IllegalAccessException ignored ) {
            return false;
        }
    }
}
