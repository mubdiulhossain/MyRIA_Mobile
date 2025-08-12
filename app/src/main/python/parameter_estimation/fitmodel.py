import numpy as np
from scipy import stats

def fitmodel(predictors = None,parameters = None): 
    #FITMODEL Estimation of the linear model.
#   Simple linear model estimation using the ROBUSTFIT function from the
#   Statistics and Machine Learning Toolbox of Matlab.
    
    #Usage:
#model = fitmodel( predictors , parameters )
#    predictors - Matrix where columns are the predictors and rows are the
#       databases.
#    parameters - Structure array with length equal to the number of databases
#        and fields corresponding to the parameters.
    
    #pnms = fieldnames(parameters)
    model = dict()
    for key in parameters:
        linResult = stats.linregress(predictors, np.hstack(parameters[key]))

        model[key] = np.array([linResult.intercept, linResult.slope])

    #print (model)

    return model