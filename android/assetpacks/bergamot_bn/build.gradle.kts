plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_bn")
    dynamicDelivery { deliveryType.set("on-demand") }
}
