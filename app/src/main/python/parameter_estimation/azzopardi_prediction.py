import numpy as np
import warnings
#import matplotlib.pyplot as plt

from parameter_estimation.fitmodel import fitmodel
from parameter_estimation.compmodel import compmodel
from parameter_estimation.azzopardi_regularize_prediction import azzopardi_regularize_prediction
    
def azzopardi_prediction(predictors = None,params = None,ASSESSFLAG = False, PLOTFLAG = False): 
    # Prediction of the parameters for the Azzopardi method
# (http://www.mathworks.com/matlabcentral/fileexchange/37395)
# as described in the paper Vostatek et al. 2016, Performance Comparison of
# Publicly Available Retinal Blood Vessel Segmentation Methods,
# DOI 10.1016/j.compmedimag.2016.07.005
# Go to exp_07_parameters_correlations to see how is the function applied.
    
    # Usage:
# [model,prediction] = azzopardi_prediction( predictors , params , ASSESSFLAG )
#    predictors - Matrix where columns are the predictors and rows are the
#       databases.
#    params - Structure array with length equal to the number of databases
#        and fields corresponding to the parameters of Azzopardi method:
#        params.s1, params.s2, params.r1, params.r2, params.s01,
#        params.s01, params.a1, params.a2.
#    ASSESSFLAG - Logical scalar, true when the the segmentation performance
#        using the predicted parameters should be assessed on each database.
#        The assessment part of the toolbox is not publicly available yet,
#        though, so cannot be done right now.
    
    #    model - Structure with information about the modeled parameters.
#    prediction - Predicted values of the parameters obtained from the
#        model.
    
    # Version from 08/2016, author Pavel Vostatek, see copyright.m for license details.
    
    if not type(params) is dict :
        raise Exception('Method parameters must be input in a structure.')
    
    modelr = fitmodel(predictors,params)
    prediction = compmodel(predictors,modelr)
    prediction = azzopardi_regularize_prediction(prediction)

    return modelr, prediction #,assessment

    """  
    if ASSESSFLAG:
        azass_,dtbs = assessazz(prediction)
        azass = np.array([[dtbs],[np.transpose(azass_)]])
        assessment = struct(azass[:])
    else:
        assessment = []
    
    if PLOTFLAG:
        if predictors.shape[2-1] > 1:
            warnings.warn('Visualization of the results if possible when only single predictor is used. Skipping plotting.')
        else:
            plotazz(predictors,np.transpose(np.array([[np.array([params.s1])],[np.array([params.s2])]])),np.transpose(np.array([[np.array([params.r1])],[np.array([params.r2])]])),np.transpose(np.array([[np.array([params.s01])],[np.array([params.s02])]])),np.transpose(np.array([[np.array([params.a1])],[np.array([params.a2])]])),modelr)
    
    return modelr,prediction,assessment
    
    ## The function below are not usable at the current form of the code.
  
def assessazz(p = None): 
    dbn,ids = gettestdbs
    rps = cellfun(lambda dbn = None: np.array([retimages_process('azzopardi',dbn,1000000000.0,'prediction')]),dbn)
    ax = arrayfun(lambda rp = None,s1 = None,s2 = None,r1 = None,r2 = None,s01 = None,s02 = None,a1 = None,a2 = None,t = None,dbn = None,ids = None: np.array([rp[0].assess('azzopardi',dbn[0],ids[0],np.array(['s1',s1,'s2',s2,'r1',r1,'r2',r2,'s01',s01,'s02',s02,'a1',a1,'a2',a2,'tau',t]),np.array(['pad',50,'heq','on']))]),np.transpose(rps),cat(1,p.s1),cat(1,p.s2),cat(1,p.r1),cat(1,p.r2),cat(1,p.s01),cat(1,p.s02),cat(1,p.a1),cat(1,p.a2),cat(1,p.t),np.transpose(dbn),np.transpose(ids))
    ax = cellfun(lambda c = None: np.array([np.array([c[:]])]),ax)
    cellfun(lambda rp = None: rp.assessment_data.cachehead,rps)
    return ax,dbn
    
    # The function below was not updated for the last version of the code.
    

def plotazz(pxr = None,azs = None,azr = None,azs0 = None,aza = None,model = None): 
    figure
    subplot(221)
    plt.plot(pxr,azs(:,1),'*k')
    hold('on')
    plt.plot(pxr,azs(:,2),'ob')
    hold('on')
    # plotmodel( sort(pxr) , model , { 's1' , 's2' } );
    plt.xlabel('FOV diameter/FOV angle')
    plt.ylabel('s')
    # title( 'Azzopardi - \sigma_1, \sigma_2' );
    plt.title('s_1, s_2')
    grid('on')
    plt.legend(np.array(['s_1','s_2',sprintf('%.2fx+%.2f',model.s1(2),model.s1(1)),sprintf('%.2fx+%.2f',model.s2(2),model.s2(1))]))
    lsline
    subplot(222)
    # plot( pxr , azr , '*' );
    # hold on;
    
    plt.plot(pxr,azr(:,1),'*k')
    hold('on')
    plt.plot(pxr,azr(:,2),'ob')
    hold('on')
    # plotmodel( sort(pxr) , model , { 'r1' , 'r2' } );
    plt.xlabel('FOV diameter/FOV angle')
    plt.ylabel('r')
    plt.title('r_1, r_2')
    grid('on')
    plt.legend(np.array(['r_1','r_2',sprintf('%.2fx+%.2f',model.r1(2),model.r1(1)),sprintf('%.2fx+%.2f',model.r2(2),model.r2(1))]))
    lsline
    subplot(223)
    # plot( pxr , azs0 , '*' );
    # hold on;
    plt.plot(pxr,azs0(:,1),'*k')
    hold('on')
    plt.plot(pxr,azs0(:,2),'ob')
    hold('on')
    # plotmodel( sort(pxr) , model , { 'r1' , 'r2' } );
    plt.xlabel('FOV diameter/FOV angle')
    plt.ylabel('s0')
    plt.title('s0_1, s0_2')
    grid('on')
    plt.legend(np.array(['s0_1','s0_2',sprintf('%.2fx+%.2f',model.s01(2),model.s01(1)),sprintf('%.2fx+%.2f',model.s02(2),model.s02(1))]))
    lsline
    subplot(224)
    # plot( pxr , aza , '*' );
    # hold on;
    plt.plot(pxr,aza(:,1),'*k')
    hold('on')
    plt.plot(pxr,aza(:,2),'ob')
    hold('on')
    # plotmodel( sort(pxr) , model , { 'r1' , 'r2' } );
    plt.xlabel('FOV diameter/FOV angle')
    plt.ylabel('a')
    plt.title('a_1, a_2')
    grid('on')
    plt.legend(np.array(['a_1','a_2',sprintf('%.2fx+%.2f',model.a1(2),model.a1(1)),sprintf('%.2fx+%.2f',model.a2(2),model.a2(1))]))
    lsline
    ##
# [figsize,figpath] = figsettings;
# fh = 1;
# set( fh , 'paperposition' , [1 1 figsize(1)*2+.5 figsize(2)] )
# print( fh , [figpath '/azzopardi_rs_new'] , '-depsc' );
# saveas( fh , [figpath '/azzopardi_rs_new'] , 'fig' );
##
    return
    
    return modelr,prediction,assessment
"""
