plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_da")
    dynamicDelivery { deliveryType.set("on-demand") }
}
