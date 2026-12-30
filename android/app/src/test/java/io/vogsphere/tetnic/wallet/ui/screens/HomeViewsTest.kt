package io.vogsphere.tetnic.wallet.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Who sees what, from §2 of the design document. The switch, the landing and the memory of the last view all come
 * from these three functions, so they cannot disagree with each other — which is the failure this guards.
 */
class HomeViewsTest
{
    @Test fun anAdministratorSeesEveryBuiltViewAndLandsOnMachines()
    {
        assertEquals(listOf(HomeView.Machines, HomeView.Groups, HomeView.Agents, HomeView.Money).filter { it in HomeViews.BUILT },
                HomeViews.available(true))
        assertEquals(HomeView.Machines, HomeViews.landing(true))
    }

    @Test fun everybodyElseLandsOnMoney()
    {
        assertEquals(listOf(HomeView.Agents, HomeView.Money).filter { it in HomeViews.BUILT }, HomeViews.available(false))
        assertEquals(HomeView.Money, HomeViews.landing(false))
        assertEquals("today's Home is My money, so nobody loses a page", HomeView.Money, HomeViews.landing(false))
    }

    @Test fun noViewOfTheFleetWithoutAnAdministratorRight()
    {
        assertEquals("no My machines for a person with no admin right on any tetnic",
                false, HomeViews.available(false).contains(HomeView.Machines))
        assertEquals(false, HomeViews.available(false).contains(HomeView.Groups))
    }

    @Test fun theRememberedViewIsHonouredAndForgottenPolitely()
    {
        assertEquals(HomeView.Money, HomeViews.restore(true, HomeView.Money))
        assertEquals("a view without a page is not opened", HomeView.Agents in HomeViews.BUILT, HomeViews.restore(true, HomeView.Agents) == HomeView.Agents)
        assertEquals(HomeView.Machines, HomeViews.restore(true, null))
        // The rights changed under the person: the remembered view is gone, and they land where they are allowed.
        assertEquals(HomeView.Money, HomeViews.restore(false, HomeView.Machines))
        assertEquals(HomeView.Money, HomeViews.restore(false, null))
    }
}
